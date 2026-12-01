package com.l1ghts.client.ui.panels;

import com.l1ghts.client.L1ghts;
import com.l1ghts.client.ai.L1ghtsAgent;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** L1ghts AI: Chat mit Marktdaten-Zugriff, exaktem Rechner und austauschbarem Sprachmodell. */
public final class AiPanel extends Panel {
	private record Msg(boolean user, String text, List<String> tools) {}

	private static final String[] QUICK = {
		"Was ist momentan die beste Money-Making-Meta?",
		"Wie kann ich aus 40 Millionen moeglichst viel Geld machen?",
		"Welche Items sind aktuell unterbewertet?",
		"Welche Items haben aktuell die hoechste Nachfrage?",
		"Wie viel TNT kann ich aus 40 Millionen herstellen?",
		"64 x 85.000",
		"Status der Daten"
	};

	private final List<Msg> msgs = Collections.synchronizedList(new ArrayList<>());
	private volatile boolean thinking;
	private int scrollLines = 0;

	public AiPanel(L1ghtsScreen scr) {
		super(scr);
		msgs.add(new Msg(false, "Hallo, ich bin L1ghts AI. Ich antworte mit den Marktdaten, die dieser Client erfasst hat, und rechne exakt. "
			+ "Fehlen Daten, sage ich es. Tipp: Frag nach Metas, Investments, Nachfrage oder gib eine Rechnung ein.", List.of()));
	}

	@Override
	public String name() {
		return "L1ghts AI";
	}

	@Override
	public void onShow() {
		scr.focusInput();
	}

	@Override
	public boolean scroll(double mx, double my, double dy) {
		scrollLines = (int) Math.max(0, scrollLines + Math.signum(dy) * 3);
		return true;
	}

	@Override
	public void onEnter() {
		send(scr.inputText());
	}

	private void send(String text) {
		String t = text == null ? "" : text.trim();
		if (t.isEmpty() || thinking) return;
		scr.setInput("");
		msgs.add(new Msg(true, t, List.of()));
		scrollLines = 0;
		thinking = true;
		svc.async(() -> {
			try {
				L1ghtsAgent.Reply r = L1ghts.agent.ask(t);
				msgs.add(new Msg(false, r.text(), r.toolsUsed()));
			} catch (RuntimeException e) {
				msgs.add(new Msg(false, "Fehler: " + e.getMessage(), List.of()));
			} finally {
				thinking = false;
				scrollLines = 0;
			}
		});
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		boolean model = L1ghts.agent.hasModel();
		ui.title("L1ghts AI", x, y, Theme.TEXT);
		ui.badge(model ? "Modell: " + L1ghts.agent.modelDescription() : "Regel-Modus (kein Sprachmodell konfiguriert)", x + 70, y - 3, model ? Theme.ACCENT_HI : Theme.AMBER);
		ui.button(x + w - 70, y - 4, 70, 16, "Neu", false, () -> {
			L1ghts.agent.reset();
			msgs.clear();
		});

		int inputH = 22, chipsH = 20;
		int chatTop = y + 16, chatBottom = y + h - inputH - chipsH - 10;
		ui.card(x, chatTop, w, chatBottom - chatTop);

		// Zeilen aufbauen (neueste unten)
		List<int[]> meta = new ArrayList<>();
		List<String> lines = new ArrayList<>();
		synchronized (msgs) {
			for (Msg m : msgs) {
				List<String> wrapped = ui.wrap((m.user() ? "Du: " : "AI: ") + m.text(), w - 28);
				for (String l : wrapped) {
					lines.add(l);
					meta.add(new int[]{m.user() ? 1 : 0});
				}
				if (!m.tools().isEmpty()) {
					lines.add("Datenfunktionen: " + String.join(", ", m.tools()));
					meta.add(new int[]{2});
				}
				lines.add("");
				meta.add(new int[]{3});
			}
		}
		if (thinking) {
			lines.add("L1ghts AI denkt nach ...");
			meta.add(new int[]{2});
		}
		int lineH = 11, visible = Math.max(1, (chatBottom - chatTop - 12) / lineH);
		int maxScroll = Math.max(0, lines.size() - visible);
		scrollLines = Math.min(scrollLines, maxScroll);
		int end = lines.size() - scrollLines, start = Math.max(0, end - visible);
		int ly = chatTop + 7;
		for (int i = start; i < end; i++) {
			int kind = meta.get(i)[0];
			int color = kind == 1 ? Theme.ACCENT_HI : kind == 2 ? Theme.FAINT : Theme.TEXT;
			ui.text(lines.get(i), x + 10, ly, color);
			ly += lineH;
		}
		if (scrollLines > 0) ui.text("... " + scrollLines + " Zeilen weiter unten", x + w - 150, chatBottom - 12, Theme.FAINT);

		// Schnellfragen
		int cx = x, cy = chatBottom + 4;
		for (String q : QUICK) {
			String label = ui.fit(q, 150);
			int cw = ui.tw(label) + 12;
			if (cx + cw > x + w) break;
			ui.button(cx, cy, cw, 16, label, false, () -> send(q));
			cx += cw + 4;
		}
		scr.input(x, y + h - inputH, w - 64, inputH, "Frage stellen oder rechnen (z.B. 250 stacks * 85k) ...");
		ui.button(x + w - 58, y + h - inputH, 58, inputH, "Senden", false, () -> send(scr.inputText()));
	}
}
