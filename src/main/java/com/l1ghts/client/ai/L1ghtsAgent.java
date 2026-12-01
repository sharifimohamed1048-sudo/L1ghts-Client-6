package com.l1ghts.client.ai;

import com.l1ghts.client.MarketService;
import com.l1ghts.client.calc.Calculator;
import com.l1ghts.client.util.Money;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * L1ghts AI. Kombiniert (1) einen exakten Rechenmodus, (2) kontrollierte Datenfunktionen und
 * (3) ein austauschbares Sprachmodell. Ohne Modell antwortet ein regelbasierter Router.
 * Die KI darf nur ueber {@link MarketTools} auf Daten zugreifen und erfindet keine Werte.
 */
public final class L1ghtsAgent {
	public static final String SYSTEM_PROMPT = """
		Du bist L1ghts AI, der Markt-Analyst des L1ghts Client fuer den Minecraft-Server HugoSMP. Antworte auf Deutsch, knapp und konkret.
		REGELN:
		1. Nenne Preise, Verkaufszahlen, Trends und Historie AUSSCHLIESSLICH aus Funktionsergebnissen. Erfinde niemals Werte.
		2. Fehlen Daten (null, "missing", "error", zu wenig Historie), sage das ausdruecklich und erklaere, welche Daten fehlen.
		3. Jede Rechnung laeuft ueber die Funktion calculate. Rechne nie im Kopf.
		4. Trenne klar zwischen gemessenen Daten und Prognosen/Heuristiken. Prognosen sind keine Garantie.
		5. Begruende Empfehlungen mit konkreten Zahlen aus den Daten. Weise auf Risiko, Liquiditaet und unbestaetigte Gebuehren hin.
		6. Du fuehrst keine Kaeufe oder Verkaeufe aus; du berätst nur.
		7. Allgemeine Fragen (Mathe, Wirtschaftsgrundlagen) darfst du normal beantworten.
		Beginne bei Marktfragen mit data_status oder den passenden Funktionen.""";

	private static final int MAX_STEPS = 8;
	private static final int MAX_HISTORY = 24;

	public record Reply(String text, List<String> toolsUsed, boolean usedModel, String error) {}

	private final MarketService svc;
	private final LlmProvider provider;
	private final MarketTools tools;
	private final OfflineRouter router;
	private final List<ChatMessage> history = new ArrayList<>();

	public L1ghtsAgent(MarketService svc, LlmProvider provider) {
		this.svc = svc;
		this.provider = provider;
		this.tools = new MarketTools(svc);
		this.router = new OfflineRouter(svc, tools);
	}

	public String modelDescription() {
		return provider.describe();
	}

	public boolean hasModel() {
		return provider.isConfigured();
	}

	public synchronized void reset() {
		history.clear();
	}

	/** Blockierend – nie auf dem Render-Thread aufrufen. */
	public synchronized Reply ask(String userText) {
		String text = userText == null ? "" : userText.trim();
		if (text.isEmpty()) return new Reply("", List.of(), false, null);

		// 1) Reiner Rechenausdruck: exakt, ohne Modell.
		if (Calculator.looksLikeMath(text)) {
			try {
				var v = Calculator.eval(text);
				return new Reply(text + " = " + Money.exact(v) + (Calculator.plain(v).length() > 12 ? "  (" + Money.format(v) + ")" : ""), List.of("calculate"), false, null);
			} catch (RuntimeException ignored) {
			}
		}
		// 2) Modell mit Funktionen
		if (provider.isConfigured()) {
			try {
				return askModel(text);
			} catch (IOException e) {
				String fallback = router.answer(text);
				return new Reply(fallback + "\n\n(Modell nicht erreichbar: " + e.getMessage() + " – Antwort aus Regel-Modus.)", List.of(), false, e.getMessage());
			}
		}
		// 3) Regel-Modus
		return new Reply(router.answer(text), List.of(), false, null);
	}

	private Reply askModel(String text) throws IOException {
		history.add(ChatMessage.user(text));
		while (history.size() > MAX_HISTORY) history.remove(0);
		List<String> used = new ArrayList<>();
		for (int step = 0; step < MAX_STEPS; step++) {
			List<ChatMessage> msgs = new ArrayList<>();
			msgs.add(ChatMessage.system(SYSTEM_PROMPT));
			msgs.addAll(history);
			LlmResponse r = provider.chat(msgs, tools.specs());
			if (!r.wantsTools()) {
				history.add(ChatMessage.assistant(r.text(), null));
				return new Reply(r.text(), used, true, null);
			}
			history.add(ChatMessage.assistant(r.text(), r.toolCalls()));
			for (ToolCall c : r.toolCalls()) {
				used.add(c.name());
				history.add(ChatMessage.tool(c.id(), tools.execute(c.name(), c.argumentsJson())));
			}
		}
		history.add(ChatMessage.assistant("Abbruch: zu viele Funktionsaufrufe.", null));
		return new Reply("Ich konnte die Frage nicht in vertretbarer Zeit beantworten (zu viele Datenabfragen). Formuliere sie bitte enger.", used, true, null);
	}
}
