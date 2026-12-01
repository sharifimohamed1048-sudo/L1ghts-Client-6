package com.l1ghts.client.ai;

import com.l1ghts.client.MarketService;
import com.l1ghts.client.analysis.BudgetPlanner;
import com.l1ghts.client.analysis.Fees;
import com.l1ghts.client.analysis.ImpactAnalyzer;
import com.l1ghts.client.analysis.InvestmentAnalyzer;
import com.l1ghts.client.analysis.Liquidity;
import com.l1ghts.client.analysis.ProfitCalc;
import com.l1ghts.client.analysis.Stats;
import com.l1ghts.client.calc.Calculator;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.model.Recipe;
import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Json;
import com.l1ghts.client.util.Money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kontrollierte Funktionen, ueber die L1ghts AI auf Marktdaten zugreift. Jede Funktion liefert ausschliesslich
 * gespeicherte/berechnete Werte; unbekannte Werte erscheinen als null und werden im Feld "missing" benannt.
 */
public final class MarketTools {
	private final MarketService svc;

	public MarketTools(MarketService svc) {
		this.svc = svc;
	}

	private static Map<String, Object> schemaD(String[][] props) {
		Map<String, Object> p = new LinkedHashMap<>();
		for (String[] x : props) p.put(x[0], Json.obj("type", x[1], "description", x[2]));
		return Json.obj("type", "object", "properties", p);
	}

	public List<ToolSpec> specs() {
		return List.of(
			new ToolSpec("calculate", "Exakte Berechnung eines mathematischen Ausdrucks (Suffixe k/m/b, Prozent, Funktionen pct/roi/growth). IMMER fuer Rechnungen verwenden.",
				schemaD(new String[][]{{"expression", "string", "z.B. 64 * 85000 oder roi(40m; 55m)"}})),
			new ToolSpec("data_status", "Welche Marktdaten sind vorhanden? Anzahl Scans, Items, Historie, fehlende Daten, Gebuehren-Status.", schemaD(new String[][]{})),
			new ToolSpec("item_stats", "Aktuelle Preise, Angebot, Nachfrage und Gewinn je Verkaufsart fuer ein Item.",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID"}})),
			new ToolSpec("price_history", "Gespeicherter Preisverlauf eines Items.",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID"}, {"days", "number", "Zeitraum in Tagen (Standard 7)"}})),
			new ToolSpec("invest_analysis", "Investment-Bewertung (STRONG BUY..AVOID) mit Begruendung, nur mit ausreichender Historie.",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID"}})),
			new ToolSpec("top_metas", "Beste aktuell gefundene Money-Making-Metas (Flip/Craft) fuer ein Budget.",
				schemaD(new String[][]{{"budget", "string", "Kapital, z.B. 40m"}, {"limit", "number", "Anzahl (Standard 5)"}})),
			new ToolSpec("budget_plan", "Aufteilung eines Kapitals auf mehrere Metas inkl. erwartetem Gewinn.",
				schemaD(new String[][]{{"budget", "string", "Kapital, z.B. 40m"}})),
			new ToolSpec("craft_profit", "Rezepte fuer ein Item mit Materialkosten, Gewinn und Nachfrage.",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID des Endprodukts"}})),
			new ToolSpec("underpriced_items", "Items, die aktuell unter ihrem historischen Durchschnitt angeboten werden.",
				schemaD(new String[][]{{"limit", "number", "Anzahl (Standard 10)"}, {"min_drop_pct", "number", "Mindest-Abschlag in % (Standard 10)"}})),
			new ToolSpec("high_demand_items", "Items mit hoher beobachteter Nachfrage (Verkaeufe pro Tag) und wenig Angebot.",
				schemaD(new String[][]{{"limit", "number", "Anzahl (Standard 10)"}})),
			new ToolSpec("related_items", "Rezept-Zusammenhaenge und Preisentwicklung verwandter Items.",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID"}})),
			new ToolSpec("why_price_changed", "Datengrundlage, um eine Preisaenderung zu erklaeren (Preis, Angebot, Verkaeufe, verwandte Items).",
				schemaD(new String[][]{{"item", "string", "Item-Name oder ID"}, {"days", "number", "Zeitraum in Tagen (Standard 7)"}}))
		);
	}

	public String execute(String name, String argsJson) {
		Map<String, Object> a;
		try {
			a = argsJson == null || argsJson.isBlank() ? new LinkedHashMap<>() : Json.parseObject(argsJson);
		} catch (RuntimeException e) {
			return Json.write(Json.obj("error", "Ungueltige Argumente: " + e.getMessage()));
		}
		try {
			return Json.write(call(name, a));
		} catch (RuntimeException e) {
			return Json.write(Json.obj("error", e.getMessage() == null ? e.toString() : e.getMessage()));
		}
	}

	public Map<String, Object> call(String name, Map<String, Object> a) {
		return switch (name) {
			case "calculate" -> calculate(Json.str(a, "expression", ""));
			case "data_status" -> dataStatus();
			case "item_stats" -> itemStats(item(a));
			case "price_history" -> priceHistory(item(a), (int) Json.num(a, "days", 7));
			case "invest_analysis" -> invest(item(a));
			case "top_metas" -> topMetas(budget(a), (int) Json.num(a, "limit", 5));
			case "budget_plan" -> budgetPlan(budget(a));
			case "craft_profit" -> craftProfit(item(a));
			case "underpriced_items" -> underpriced((int) Json.num(a, "limit", 10), Json.num(a, "min_drop_pct", 10));
			case "high_demand_items" -> highDemand((int) Json.num(a, "limit", 10));
			case "related_items" -> related(item(a));
			case "why_price_changed" -> why(item(a), (int) Json.num(a, "days", 7));
			default -> Json.obj("error", "Unbekannte Funktion: " + name);
		};
	}

	// ------------------------------------------------------------------ Helfer

	private String item(Map<String, Object> a) {
		String raw = Json.str(a, "item", "");
		String id = ItemNames.resolve(raw, new ArrayList<>(svc.db.knownItems()));
		if (id == null) throw new IllegalArgumentException("Item '" + raw + "' ist in den gespeicherten Daten nicht bekannt.");
		return id;
	}

	private double budget(Map<String, Object> a) {
		Object b = a.get("budget");
		if (b instanceof Number n) return n.doubleValue();
		if (b instanceof String s) {
			var v = Money.parse(s);
			if (v != null) return v.doubleValue();
			try {
				return Calculator.eval(s).doubleValue();
			} catch (RuntimeException ignored) {
			}
		}
		return svc.cfg.budget;
	}

	static Double r(double v) {
		if (!Stats.ok(v)) return null;
		return Math.round(v * 100.0) / 100.0;
	}

	private List<String> feeWarning() {
		return svc.cfg.feesConfirmed ? List.of() : List.of("Gebuehren/Steuern sind nicht bestaetigt (Standard 0 %): Gewinne koennen ueberschaetzt sein.");
	}

	// ------------------------------------------------------------------ Funktionen

	Map<String, Object> calculate(String expr) {
		try {
			var v = Calculator.eval(expr);
			return Json.obj("expression", expr, "result", Calculator.plain(v), "formatted", Money.exact(v));
		} catch (RuntimeException e) {
			return Json.obj("error", "Rechenfehler: " + e.getMessage());
		}
	}

	Map<String, Object> dataStatus() {
		MarketDb.Counts c = svc.db.counts();
		var snap = svc.snapshot();
		int withSales = 0, withNpc = 0, withOrder = 0, withAh = 0;
		for (ItemMarket m : snap.all()) {
			if (m.hasSales()) withSales++;
			if (m.hasNpc()) withNpc++;
			if (m.hasOrder()) withOrder++;
			if (m.hasAh()) withAh++;
		}
		List<String> missing = new ArrayList<>();
		if (c.scans() == 0) missing.add("Noch keine Scans: Auction House, Orders und Sell-Menue im Spiel oeffnen.");
		if (withNpc == 0) missing.add("Keine Sell-Preise erfasst (Sell-Menue oeffnen).");
		if (withOrder == 0) missing.add("Keine Order-Preise erfasst (Order-Menue oeffnen).");
		if (withSales == 0) missing.add("Keine Verkaufsdaten: Nachfrage unbekannt (AH regelmaessig oeffnen, mindestens 24h).");
		if (!svc.cfg.feesConfirmed) missing.add("Gebuehren/Steuern nicht bestaetigt.");
		return Json.obj("scans", c.scans(), "activeListings", c.activeListings(), "itemsWithHistory", c.items(),
			"observations", c.observations(), "firstScan", c.firstScanTs(), "lastScan", c.lastScanTs(),
			"itemsInSnapshot", snap.size(), "itemsWithAh", withAh, "itemsWithSellPrice", withNpc, "itemsWithOrderPrice", withOrder,
			"itemsWithSalesData", withSales, "recipes", svc.recipes.size(), "feesConfirmed", svc.cfg.feesConfirmed, "missing", missing);
	}

	Map<String, Object> itemStats(String id) {
		ItemMarket m = svc.snapshot().get(id);
		if (m == null) return Json.obj("item", id, "error", "Keine aktuellen Marktdaten (zu alt oder nie erfasst).");
		Fees f = Fees.from(svc.cfg);
		List<Object> routes = new ArrayList<>();
		for (var e : ProfitCalc.evalRoutes(m, m.hasAh() ? m.ahLow() : 0, 64, f)) {
			routes.add(Json.obj("route", e.route().label, "grossUnit", r(e.gross().doubleValue()), "netUnit", r(e.net().doubleValue())));
		}
		List<String> missing = new ArrayList<>();
		if (!m.hasNpc()) missing.add("Sell-Preis unbekannt");
		if (!m.hasOrder()) missing.add("Order-Preis unbekannt");
		if (!m.hasSales()) missing.add("Verkaufsdaten unbekannt");
		return Json.obj("item", id, "name", ItemNames.pretty(id), "ahListings", m.listings(), "ahUnits", m.units(),
			"ahLowUnit", r(m.ahLow()), "ahMedianUnit", r(m.ahMedian()), "ahAvgUnit", r(m.ahAvg()),
			"sellPriceUnit", r(m.npcSell()), "bestOrderUnit", r(m.orderPayout()),
			"soldPerDay", r(m.soldPerDay()), "salesReliable", m.salesReliable(),
			"liquidityLabel", Liquidity.label(Liquidity.scoreAh(m, 64)), "routesNetPerUnit", routes,
			"missing", missing, "warnings", feeWarning());
	}

	Map<String, Object> priceHistory(String id, int days) {
		long now = System.currentTimeMillis();
		long bucket = days <= 2 ? 3_600_000L : MarketDb.DAY / 4;
		var s = svc.db.series(id, now - days * MarketDb.DAY, bucket);
		List<Object> pts = new ArrayList<>();
		int step = Math.max(1, s.size() / 40);
		for (int i = 0; i < s.size(); i += step) {
			var p = s.get(i);
			pts.add(Json.obj("ts", p.ts(), "median", r(p.median()), "min", r(p.min()), "listings", p.listings(), "units", p.units()));
		}
		return Json.obj("item", id, "days", days, "points", pts, "changePct", r(ImpactAnalyzer.changePct(s)),
			"note", s.isEmpty() ? "Keine gespeicherten Daten fuer diesen Zeitraum." : "Nur tatsaechlich erfasste Messpunkte.");
	}

	Map<String, Object> invest(String id) {
		var a = svc.assess(id);
		List<Object> factors = new ArrayList<>();
		for (var f : a.factors()) factors.add(Json.obj("name", f.name(), "impact", r(f.impact()), "text", f.text(), "isForecast", f.forecast()));
		return Json.obj("item", id, "rating", a.rating().label, "score", r(a.score()), "risk", r(a.risk()),
			"currentPrice", r(a.currentPrice()), "meanPrice", r(a.meanPrice()), "unusuallyLow", a.unusuallyLow(), "unusuallyHigh", a.unusuallyHigh(),
			"dataPoints", a.dataPoints(), "historyDays", r(a.historyDays()), "factors", factors,
			"forecastReturnPctHeuristic", r(a.forecastReturnPct()), "forecastRangePctHeuristic", List.of(r(a.forecastLowPct()) == null ? 0 : r(a.forecastLowPct()), r(a.forecastHighPct()) == null ? 0 : r(a.forecastHighPct())),
			"warnings", a.warnings(), "summary", a.summary(), "forecastNote", "Prognose ist eine Heuristik, keine gemessene Groesse.");
	}

	static Map<String, Object> opp(Opportunity o) {
		return Json.obj("name", o.name(), "type", o.type().name(), "quantity", o.quantity(), "investment", r(o.investment()),
			"revenueNet", r(o.revenue()), "profit", r(o.profit()), "roiPct", r(o.roiPct()), "unitCost", r(o.unitCost()), "unitNet", r(o.unitNet()),
			"liquidity", r(o.liquidity()), "risk", o.riskLabel(), "daysToSell", r(o.daysToSell()), "capacity", o.capacityNote(),
			"steps", o.steps(), "warnings", o.warnings());
	}

	Map<String, Object> topMetas(double budget, int limit) {
		List<Opportunity> l = svc.findFor(budget);
		List<Object> out = new ArrayList<>();
		for (Opportunity o : l) {
			if (o.quantity() <= 0) continue;
			out.add(opp(o));
			if (out.size() >= limit) break;
		}
		return Json.obj("budget", budget, "metas", out, "found", l.size(),
			"note", out.isEmpty() ? "Keine realistisch verkaeuflichen Metas mit den vorhandenen Daten gefunden." : "Gewinne nach Gebuehren, begrenzt durch Angebot und beobachtete Nachfrage.", "warnings", feeWarning());
	}

	Map<String, Object> budgetPlan(double budget) {
		BudgetPlanner.Plan p = svc.plan(budget);
		List<Object> al = new ArrayList<>();
		for (var a : p.allocations()) al.add(Json.obj("meta", a.opp().name(), "quantity", a.quantity(), "invest", r(a.invest()), "profit", r(a.profit()), "risk", a.opp().riskLabel()));
		return Json.obj("budget", budget, "invested", r(p.invested()), "kept", r(p.reserve()), "expectedProfit", r(p.expectedProfit()),
			"expectedRoiPct", r(p.expectedRoiPct()), "allocations", al, "warnings", feeWarning(),
			"note", "Reserve wird bewusst nicht investiert; Metas mit gleichen Materialien sind nicht gegeneinander abgeglichen.");
	}

	Map<String, Object> craftProfit(String id) {
		var snap = svc.snapshot();
		ItemMarket m = snap.get(id);
		List<Object> out = new ArrayList<>();
		for (Recipe rec : svc.recipes.producing(id)) {
			double cost = 0;
			boolean ok = true;
			List<Object> mats = new ArrayList<>();
			for (var e : rec.in().entrySet()) {
				ItemMarket im = snap.get(e.getKey());
				double unit = im == null ? Double.NaN : im.hasAh() ? im.ahLow() : Double.NaN;
				if (!Stats.ok(unit)) ok = false;
				else cost += unit * e.getValue();
				mats.add(Json.obj("item", e.getKey(), "perCraft", e.getValue(), "unitPriceAh", r(unit)));
			}
			Map<String, Object> o = Json.obj("recipe", rec.in(), "outputPerCraft", rec.outCount(), "materials", mats);
			if (ok) {
				double unitCost = cost / rec.outCount();
				o.put("costPerUnit", r(unitCost));
				if (m != null) {
					Fees f = Fees.from(svc.cfg);
					List<Object> routes = new ArrayList<>();
					for (var e : ProfitCalc.evalRoutes(m, unitCost, 64, f)) routes.add(Json.obj("route", e.route().label, "profitUnit", r(e.profitUnit().doubleValue()), "profitStack", r(e.profitStack().doubleValue()), "roiPct", r(e.roiPct().doubleValue())));
					o.put("routes", routes);
					o.put("soldPerDay", r(m.soldPerDay()));
				}
			} else {
				o.put("error", "Nicht alle Materialpreise im Auction House bekannt.");
			}
			out.add(o);
		}
		return Json.obj("item", id, "recipes", out, "warnings", feeWarning(), "note", out.isEmpty() ? "Kein Rezept in der Rezeptsammlung (recipes_custom.json ergaenzen)." : "Nur AH-Einkauf der Materialien betrachtet.");
	}

	Map<String, Object> underpriced(int limit, double minDrop) {
		long now = System.currentTimeMillis();
		List<Object> out = new ArrayList<>();
		for (String[] s : ImpactAnalyzer.belowAverage(svc.snapshot(), svc.db, now - 30 * MarketDb.DAY, 3_600_000L, minDrop, limit)) {
			out.add(Json.obj("item", s[0], "belowAveragePct", Double.parseDouble(s[1]), "currentLow", Double.parseDouble(s[2]), "historicAverage", r(Double.parseDouble(s[3])), "dataPoints", Integer.parseInt(s[4])));
		}
		return Json.obj("items", out, "note", out.isEmpty() ? "Keine Items mit ausreichender Historie unter dem Durchschnitt." : "Basis: gespeicherte Historie (>= " + InvestmentAnalyzer.MIN_POINTS + " Punkte).");
	}

	Map<String, Object> highDemand(int limit) {
		List<ItemMarket> l = new ArrayList<>();
		for (ItemMarket m : svc.snapshot().all()) if (m.hasSales() && m.soldPerDay() > 0) l.add(m);
		l.sort(Comparator.comparingDouble((ItemMarket m) -> m.soldPerDay() / Math.max(1, m.units())).reversed());
		List<Object> out = new ArrayList<>();
		for (ItemMarket m : l) {
			out.add(Json.obj("item", m.item(), "soldPerDay", r(m.soldPerDay()), "unitsListed", m.units(), "listings", m.listings(), "ahLowUnit", r(m.ahLow()), "salesReliable", m.salesReliable()));
			if (out.size() >= limit) break;
		}
		return Json.obj("items", out, "note", out.isEmpty() ? "Keine Verkaufsdaten vorhanden." : "Verkaeufe werden aus verschwundenen AH-Angeboten abgeleitet (Naeherung).");
	}

	Map<String, Object> related(String id) {
		long now = System.currentTimeMillis();
		List<Object> out = new ArrayList<>();
		for (var l : ImpactAnalyzer.relatedItems(id, svc.db, svc.recipes, svc.snapshot(), now - 14 * MarketDb.DAY, 3_600_000L)) {
			out.add(Json.obj("item", l.item(), "relation", l.relation(), "changePct", r(l.changePct()), "correlation", r(l.correlation()), "text", l.text()));
		}
		return Json.obj("item", id, "related", out);
	}

	Map<String, Object> why(String id, int days) {
		long now = System.currentTimeMillis();
		var s = svc.db.series(id, now - days * MarketDb.DAY, 3_600_000L);
		Map<String, Object> o = Json.obj("item", id, "days", days, "priceChangePct", r(ImpactAnalyzer.changePct(s)), "dataPoints", s.size());
		if (s.size() >= 2) {
			var first = s.get(0);
			var last = s.get(s.size() - 1);
			o.put("priceFirst", r(first.median()));
			o.put("priceLast", r(last.median()));
			o.put("unitsListedFirst", first.units());
			o.put("unitsListedLast", last.units());
			if (first.units() > 0) o.put("supplyChangePct", r((last.units() - first.units()) * 100.0 / first.units()));
		}
		ItemMarket m = svc.snapshot().get(id);
		if (m != null) o.put("soldPerDay", r(m.soldPerDay()));
		o.put("related", related(id).get("related"));
		o.put("note", "Ursachen sind nicht direkt messbar. Nur Preis-, Angebots- und Verkaufsdaten sowie verwandte Items sind belegt; Schlussfolgerungen daraus sind Interpretation.");
		return o;
	}
}
