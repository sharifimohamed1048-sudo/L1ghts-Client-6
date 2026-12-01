package com.l1ghts.client.ai;

import com.l1ghts.client.MarketService;
import com.l1ghts.client.calc.Calculator;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Json;
import com.l1ghts.client.util.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regelbasierte Antworten ohne Sprachmodell. Greift auf dieselben Datenfunktionen zu wie die KI,
 * versteht aber nur typische Fragen. Fuer freie Fragen wird ein LLM (Settings) benoetigt.
 */
public final class OfflineRouter {
	private static final Pattern AMOUNT = Pattern.compile("([0-9][0-9.,]*)\\s*(millionen|million|mio|mrd|tsd|k|m|b|t)?(?![a-z])", Pattern.CASE_INSENSITIVE);

	private final MarketService svc;
	private final MarketTools tools;

	public OfflineRouter(MarketService svc, MarketTools tools) {
		this.svc = svc;
		this.tools = tools;
	}

	static List<BigDecimal> amounts(String text) {
		List<BigDecimal> out = new ArrayList<>();
		Matcher m = AMOUNT.matcher(text);
		while (m.find()) {
			BigDecimal n = Money.parseNumber(m.group(1));
			if (n == null) continue;
			out.add(n.multiply(Money.multiplier(m.group(2))));
		}
		return out;
	}

	public String answer(String text) {
		String t = ItemNames.fold(text);
		List<BigDecimal> am = amounts(text);
		String item = ItemNames.findInSentence(text, svc.db.knownItems());
		double budget = am.isEmpty() ? svc.cfg.budget : am.get(0).doubleValue();

		if (t.contains("prozent") && am.size() >= 2) {
			BigDecimal pct = am.get(0).multiply(BigDecimal.valueOf(100)).divide(am.get(1), 4, RoundingMode.HALF_UP);
			return Money.exact(am.get(0)) + " sind " + Calculator.plain(pct) + " % von " + Money.exact(am.get(1)) + ".";
		}
		if (t.contains("roi") && am.size() >= 2) {
			return "ROI = (" + Money.exact(am.get(1)) + " - " + Money.exact(am.get(0)) + ") / " + Money.exact(am.get(0)) + " = "
				+ Calculator.plain(Calculator.eval("roi(" + am.get(0).toPlainString() + ";" + am.get(1).toPlainString() + ")")) + " %.";
		}
		if (t.contains("status") || t.contains("welche daten")) return status();
		if (t.contains("unterbewertet") || t.contains("unter dem durchschnitt") || t.contains("guenstig im vergleich")) return underpriced();
		if (t.contains("nachfrage") && item == null) return demand();
		if (item != null && (t.contains("warum") || t.contains("gestiegen") || t.contains("gefallen"))) return why(item);
		if (item != null && (t.contains("herstellen") || t.contains("craft")) && (t.contains("wie viel") || t.contains("wieviel")) && !am.isEmpty()) return howMany(item, am.get(0));
		if (item != null && (t.contains("craft") || t.contains("rezept") || t.contains("herstell"))) return craft(item);
		if (item != null && (t.contains("kauf") || t.contains("invest") || t.contains("lohnt") || t.contains("verkauf"))) return invest(item);
		if (t.contains("aufteil") || t.contains("kapital") || t.contains("verteil") || (t.contains("wie kann ich aus") && t.contains("machen"))) return plan(budget);
		if (t.contains("meta") || t.contains("geld machen") || t.contains("profit") || t.contains("gewinn")) return metas(budget);
		if (item != null) return stats(item);
		return "Ohne konfiguriertes Sprachmodell verstehe ich nur typische Fragen: Rechnungen (z.B. 64 * 85k), \"beste Meta mit 40m\", "
			+ "\"Sollte ich <Item> kaufen?\", \"Was ist unterbewertet?\", \"Welche Items haben hohe Nachfrage?\", \"Warum ist <Item> gestiegen?\", "
			+ "\"Wie viel TNT kann ich aus 40 Millionen herstellen?\", \"Status der Daten\". Fuer freie Fragen in den Settings ein Modell eintragen (llmBaseUrl, llmModel, API-Key).";
	}

	private Map<String, Object> call(String name, Object... kv) {
		Map<String, Object> a = Json.obj(kv);
		return tools.call(name, a);
	}

	private static String n(Object o) {
		return o instanceof Number x ? Money.format(x.doubleValue()) : "n/a";
	}

	private static String warn(Object w) {
		List<Object> l = Json.list(w);
		if (l == null || l.isEmpty()) return "";
		StringBuilder b = new StringBuilder("\n\nHinweise:");
		for (Object o : l) b.append("\n- ").append(o);
		return b.toString();
	}

	private String status() {
		Map<String, Object> s = call("data_status");
		StringBuilder b = new StringBuilder();
		b.append("Datenlage: ").append(n(s.get("scans"))).append(" Scans, ").append(n(s.get("itemsWithHistory"))).append(" Items mit Historie, ")
			.append(n(s.get("itemsWithAh"))).append(" Items aktuell im AH, ").append(n(s.get("itemsWithSalesData"))).append(" mit Verkaufsdaten.");
		List<Object> missing = Json.list(s.get("missing"));
		if (missing != null && !missing.isEmpty()) {
			b.append("\n\nFehlt noch:");
			for (Object o : missing) b.append("\n- ").append(o);
		}
		return b.toString();
	}

	private String metas(double budget) {
		Map<String, Object> r = call("top_metas", "budget", budget, "limit", 5.0);
		List<Object> l = Json.list(r.get("metas"));
		if (l == null || l.isEmpty()) return "Mit den bisher erfassten Daten habe ich keine realistisch verkaeuflichen Meta gefunden. " + status();
		StringBuilder b = new StringBuilder("Beste Metas fuer " + Money.format(budget) + " (nach Gebuehren, Mengen durch Angebot und Nachfrage begrenzt):");
		int i = 1;
		for (Object o : l) {
			Map<String, Object> m = Json.map(o);
			b.append("\n\n").append(i++).append(". ").append(m.get("name"))
				.append("\n   Menge ").append(m.get("quantity")).append(", Einsatz ").append(n(m.get("investment"))).append(", Gewinn ").append(n(m.get("profit")))
				.append(" (ROI ").append(n(m.get("roiPct"))).append(" %), Risiko ").append(m.get("risk"))
				.append("\n   ").append(m.get("capacity"));
		}
		return b + warn(r.get("warnings"));
	}

	private String plan(double budget) {
		Map<String, Object> r = call("budget_plan", "budget", budget);
		List<Object> al = Json.list(r.get("allocations"));
		if (al == null || al.isEmpty()) return "Fuer " + Money.format(budget) + " habe ich mit den vorhandenen Daten keine ausreichend liquide Aufteilung gefunden.";
		StringBuilder b = new StringBuilder("Vorschlag fuer " + Money.format(budget) + ": investiere " + n(r.get("invested")) + ", behalte " + n(r.get("kept")) + " als Reserve. Erwarteter Gewinn " + n(r.get("expectedProfit")) + " (" + n(r.get("expectedRoiPct")) + " % ROI).");
		for (Object o : al) {
			Map<String, Object> a = Json.map(o);
			b.append("\n- ").append(a.get("meta")).append(": ").append(a.get("quantity")).append(" Stk, Einsatz ").append(n(a.get("invest"))).append(", Gewinn ").append(n(a.get("profit")));
		}
		return b + warn(r.get("warnings"));
	}

	private String invest(String item) {
		Map<String, Object> r = call("invest_analysis", "item", item);
		if (r.containsKey("error")) return String.valueOf(r.get("error"));
		StringBuilder b = new StringBuilder(String.valueOf(r.get("summary")));
		List<Object> f = Json.list(r.get("factors"));
		if (f != null) for (Object o : f) b.append("\n- ").append(Json.map(o).get("text"));
		return b + warn(r.get("warnings"));
	}

	private String underpriced() {
		Map<String, Object> r = call("underpriced_items", "limit", 10.0, "min_drop_pct", 10.0);
		List<Object> l = Json.list(r.get("items"));
		if (l == null || l.isEmpty()) return String.valueOf(r.get("note"));
		StringBuilder b = new StringBuilder("Aktuell unter dem historischen Durchschnitt:");
		for (Object o : l) {
			Map<String, Object> m = Json.map(o);
			b.append("\n- ").append(ItemNames.pretty((String) m.get("item"))).append(": ").append(m.get("belowAveragePct")).append(" % unter Durchschnitt (jetzt ").append(n(m.get("currentLow"))).append(", Schnitt ").append(n(m.get("historicAverage"))).append(")");
		}
		return b.toString();
	}

	private String demand() {
		Map<String, Object> r = call("high_demand_items", "limit", 10.0);
		List<Object> l = Json.list(r.get("items"));
		if (l == null || l.isEmpty()) return String.valueOf(r.get("note"));
		StringBuilder b = new StringBuilder("Hoechste beobachtete Nachfrage (Verkaeufe/Tag vs. Angebot):");
		for (Object o : l) {
			Map<String, Object> m = Json.map(o);
			b.append("\n- ").append(ItemNames.pretty((String) m.get("item"))).append(": ").append(m.get("soldPerDay")).append("/Tag, ").append(m.get("unitsListed")).append(" Stk im Angebot");
		}
		return b + "\n\n" + r.get("note");
	}

	private String why(String item) {
		Map<String, Object> r = call("why_price_changed", "item", item, "days", 7.0);
		StringBuilder b = new StringBuilder(ItemNames.pretty(item) + " (7 Tage): ");
		if (r.get("priceChangePct") == null) return b + "zu wenige gespeicherte Daten, um eine Aenderung zu belegen.";
		b.append("Preis ").append(n(r.get("priceFirst"))).append(" -> ").append(n(r.get("priceLast"))).append(" (").append(r.get("priceChangePct")).append(" %).");
		if (r.get("supplyChangePct") != null) b.append(" Angebotene Menge ").append(r.get("supplyChangePct")).append(" %.");
		List<Object> rel = Json.list(r.get("related"));
		if (rel != null) for (Object o : rel) {
			Map<String, Object> m = Json.map(o);
			if (m.get("changePct") != null) b.append("\n- ").append(ItemNames.pretty((String) m.get("item"))).append(" (").append(m.get("relation")).append("): ").append(m.get("changePct")).append(" %");
		}
		return b + "\n\nDas sind belegte Datenpunkte; die eigentliche Ursache ist daraus nur zu interpretieren.";
	}

	private String craft(String item) {
		Map<String, Object> r = call("craft_profit", "item", item);
		List<Object> l = Json.list(r.get("recipes"));
		if (l == null || l.isEmpty()) return String.valueOf(r.get("note"));
		StringBuilder b = new StringBuilder("Crafting " + ItemNames.pretty(item) + ":");
		for (Object o : l) {
			Map<String, Object> m = Json.map(o);
			if (m.containsKey("error")) { b.append("\n- ").append(m.get("error")); continue; }
			b.append("\n- Kosten je Stk ").append(n(m.get("costPerUnit")));
			List<Object> routes = Json.list(m.get("routes"));
			if (routes != null) for (Object ro : routes) {
				Map<String, Object> x = Json.map(ro);
				b.append("\n   ").append(x.get("route")).append(": Gewinn/Stk ").append(n(x.get("profitUnit"))).append(", Stack ").append(n(x.get("profitStack"))).append(", ROI ").append(n(x.get("roiPct"))).append(" %");
			}
			if (m.get("soldPerDay") != null) b.append("\n   Nachfrage: ").append(m.get("soldPerDay")).append(" Stk/Tag beobachtet");
		}
		return b + warn(r.get("warnings"));
	}

	private String howMany(String item, BigDecimal budget) {
		Map<String, Object> r = call("craft_profit", "item", item);
		List<Object> l = Json.list(r.get("recipes"));
		if (l != null) for (Object o : l) {
			Map<String, Object> m = Json.map(o);
			if (m.get("costPerUnit") instanceof Number c && c.doubleValue() > 0) {
				BigDecimal cost = BigDecimal.valueOf(c.doubleValue());
				BigDecimal qty = budget.divide(cost, 0, RoundingMode.DOWN);
				return "Mit " + Money.exact(budget) + " kannst du etwa " + Money.exact(qty) + "x " + ItemNames.pretty(item) + " herstellen (Materialkosten je Stk " + Money.exact(cost) + ", aktuelle AH-Preise). "
					+ "Ob sich so viel verkaufen laesst, haengt von der Nachfrage ab – siehe Crafting-Tab.";
			}
		}
		return "Fuer " + ItemNames.pretty(item) + " fehlen Materialpreise oder Rezept.";
	}

	private String stats(String item) {
		Map<String, Object> r = call("item_stats", "item", item);
		if (r.containsKey("error")) return String.valueOf(r.get("error"));
		return ItemNames.pretty(item) + ": AH guenstigstes " + n(r.get("ahLowUnit")) + " je Stk (" + r.get("ahListings") + " Angebote, " + r.get("ahUnits") + " Stk), Median " + n(r.get("ahMedianUnit"))
			+ ", Sell-Preis " + n(r.get("sellPriceUnit")) + ", beste Order " + n(r.get("bestOrderUnit")) + ", Verkaeufe/Tag " + n(r.get("soldPerDay")) + ".";
	}
}
