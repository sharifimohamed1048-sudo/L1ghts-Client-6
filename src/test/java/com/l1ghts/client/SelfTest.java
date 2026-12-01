package com.l1ghts.client;

import com.l1ghts.client.ai.L1ghtsAgent;
import com.l1ghts.client.ai.LlmProvider;
import com.l1ghts.client.ai.MarketTools;
import com.l1ghts.client.ai.OpenAiCompatProvider;
import com.l1ghts.client.ai.SecretStore;
import com.l1ghts.client.analysis.BudgetPlanner;
import com.l1ghts.client.analysis.Fees;
import com.l1ghts.client.analysis.InvestmentAnalyzer;
import com.l1ghts.client.analysis.MetaDiscovery;
import com.l1ghts.client.analysis.ProfitCalc;
import com.l1ghts.client.analysis.RecipeBook;
import com.l1ghts.client.calc.Calculator;
import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.MarketSnapshot;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.model.Rating;
import com.l1ghts.client.model.RawListing;
import com.l1ghts.client.model.RefKind;
import com.l1ghts.client.model.ScanKind;
import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.util.Json;
import com.l1ghts.client.util.Money;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Selbsttest ohne Minecraft und ohne JUnit. Start: ./gradlew selfTest */
public final class SelfTest {
	static int pass = 0, fail = 0;

	static void check(String name, boolean ok, String detail) {
		if (ok) pass++;
		else fail++;
		System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
	}

	static void eq(String name, Object expected, Object actual) {
		check(name, String.valueOf(expected).equals(String.valueOf(actual)), "erwartet " + expected + " war " + actual);
	}

	static void near(String name, double expected, double actual, double eps) {
		check(name, Math.abs(expected - actual) <= eps, "erwartet " + expected + " war " + actual);
	}

	static RawListing l(String item, int count, double total, String seller) {
		return new RawListing(item, item, count, total, seller, Double.NaN, false);
	}

	public static void main(String[] args) throws Exception {
		calculator();
		money();
		json();
		database();
		discovery();
		investment();
		ai();
		secrets();
		System.out.println("\n" + pass + " bestanden, " + fail + " fehlgeschlagen");
		if (fail > 0) System.exit(1);
	}

	static void calculator() {
		eq("64 x 85.000", "5440000", Calculator.evalFormatted("64 × 85.000"));
		eq("85k * 64", "5440000", Calculator.evalFormatted("85k * 64"));
		eq("250 stacks * 100", "1600000", Calculator.evalFormatted("250 stacks * 100"));
		check("40m / 108", Calculator.evalFormatted("40m / 108").startsWith("370370.3703"), Calculator.evalFormatted("40m / 108"));
		eq("0.250 bleibt Dezimal", "0.25", Calculator.evalFormatted("0.250"));
		eq("85.000 = Tausender", "85000", Calculator.evalFormatted("85.000"));
		eq("Prozent 15m auf 40m", "37.5", Calculator.evalFormatted("pct(15m; 40m)"));
		eq("ROI", "37.5", Calculator.evalFormatted("roi(40m; 55m)"));
		eq("Klammern/Punkt vor Strich", "14", Calculator.evalFormatted("2 + 3 * 4"));
		eq("Potenz", "1024", Calculator.evalFormatted("2^10"));
		eq("Prozent von", "6000000", Calculator.evalFormatted("15% of 40m"));
		eq("0.1+0.2 exakt", "0.3", Calculator.evalFormatted("0.1 + 0.2"));
		eq("Mio-Suffix", "1500000", Calculator.evalFormatted("1,5 Mio"));
		boolean threw = false;
		try { Calculator.eval("5 / 0"); } catch (Calculator.CalcException e) { threw = true; }
		check("Division durch 0 wird gemeldet", threw, "keine Exception");
		check("Text ist keine Mathe", !Calculator.looksLikeMath("Was ist die beste Meta?"), "faelschlich Mathe");
	}

	static void money() {
		eq("parse 1.5M", "1500000.0", Money.parse("1.5M").setScale(1).toPlainString());
		eq("parse 2,5 Mio", "2500000.0", Money.parse("2,5 Mio").setScale(1).toPlainString());
		eq("parse 1.234.567", "1234567", Money.parse("1.234.567").toPlainString());
		eq("parse $1,234.50", "1234.50", Money.parse("$1,234.50").toPlainString());
		eq("format", "1.25M", Money.format(1_250_000));
		eq("exact", "5.440.000", Money.exact(new BigDecimal("5440000")));
	}

	static void json() {
		Map<String, Object> m = Json.parseObject("{\"a\":[1,2.5,\"x\\n\"],\"b\":{\"c\":true,\"d\":null}}");
		eq("json roundtrip", "{\"a\":[1,2.5,\"x\\n\"],\"b\":{\"c\":true,\"d\":null}}", Json.write(m));
	}

	/** Baut 72 stuendliche AH-Scans. TNT wird verkauft (ein Angebot pro Scan verschwindet), Gold-Block nicht. */
	static MarketService buildScenario(L1ghtsConfig cfg, boolean withSales) {
		MarketDb db = MarketDb.open(null);
		MarketService svc = new MarketService(cfg, db, RecipeBook.load(null));
		long base = 1_700_000_000_000L;
		for (int i = 0; i < 72; i++) {
			List<RawListing> scan = new ArrayList<>();
			for (int s = 0; s < 10; s++) scan.add(l("minecraft:sand", 64, 64 * 2.0, "sandy" + s));
			for (int s = 0; s < 8; s++) scan.add(l("minecraft:gunpowder", 64, 64 * 20.0, "gp" + s));
			for (int s = 0; s < 5; s++) scan.add(l("minecraft:tnt", 64, 64 * 150.0, "tnt" + (withSales ? i + s : s)));
			for (int s = 0; s < 6; s++) scan.add(l("minecraft:gold_ingot", 64, 64 * 100.0, "gi" + s));
			for (int s = 0; s < 3; s++) scan.add(l("minecraft:gold_block", 1, 1500.0, "gb" + s));
			db.recordScan(ScanKind.AUCTION, base + i * 3_600_000L, "AH", scan, cfg);
		}
		svc.refreshNowAt(base + 71 * 3_600_000L + 1000);
		return svc;
	}

	static void database() throws Exception {
		L1ghtsConfig cfg = new L1ghtsConfig();
		MarketService svc = buildScenario(cfg, true);
		ItemMarket tnt = svc.snapshot().get("minecraft:tnt");
		check("TNT im Snapshot", tnt != null && tnt.hasAh(), "fehlt");
		near("TNT guenstigster Preis/Stk", 150, tnt.ahLow(), 1e-9);
		eq("TNT Angebote", 5, tnt.listings());
		check("TNT Verkaeufe pro Tag abgeleitet (>1000/Tag)", tnt.hasSales() && tnt.soldPerDay() > 1000, "soldPerDay=" + tnt.soldPerDay());
		check("Beobachtung > 1 Tag = belastbar", tnt.salesReliable(), "nicht belastbar");
		ItemMarket gb = svc.snapshot().get("minecraft:gold_block");
		check("Gold-Block: beobachtet, aber 0 Verkaeufe", gb.hasSales() && gb.soldPerDay() == 0, "soldPerDay=" + gb.soldPerDay());
		long base = 1_700_000_000_000L;
		var series = svc.db.series("minecraft:tnt", base, 3_600_000L);
		eq("Historie: 72 Messpunkte", 72, series.size());

		// Referenzpreise aus Order-/Sell-Scans
		svc.db.recordScan(ScanKind.SELL, base + 71 * 3_600_000L + 500, "Sell", List.of(l("minecraft:sand", 1, 1.5, null)), cfg);
		svc.db.recordScan(ScanKind.ORDER, base + 71 * 3_600_000L + 600, "Orders", List.of(l("minecraft:sand", 1, 3.0, null), l("minecraft:sand", 1, 2.5, null)), cfg);
		MarketSnapshot s2 = svc.db.buildSnapshot(base + 71 * 3_600_000L + 1000, cfg);
		near("Sell-Preis erfasst", 1.5, s2.get("minecraft:sand").npcSell(), 1e-9);
		near("hoechste Order", 3.0, s2.get("minecraft:sand").orderPayout(), 1e-9);

		// Export/Import
		Path f = Files.createTempFile("l1ghts", ".json");
		svc.db.exportJson(f);
		MarketDb db2 = MarketDb.open(null);
		int n = db2.importJson(f);
		check("Import liefert Zeilen", n > 100, "n=" + n);
		eq("Import: Historie identisch", 72, db2.series("minecraft:tnt", base, 3_600_000L).size());
		Files.deleteIfExists(f);
		// Seitenwechsel darf keine Verkaeufe erfinden
		MarketDb db3 = MarketDb.open(null);
		List<RawListing> p1 = new ArrayList<>(), p2 = new ArrayList<>();
		for (int i = 0; i < 6; i++) { p1.add(l("minecraft:diamond", 1, 100 + i, "a" + i)); p2.add(l("minecraft:diamond", 1, 200 + i, "b" + i)); }
		for (int i = 0; i < 4; i++) { db3.recordScan(ScanKind.AUCTION, base + i * 1000L, "AH", i % 2 == 0 ? p1 : p2, cfg); }
		var r = db3.recordScan(ScanKind.AUCTION, base + 9000, "AH", p1, cfg);
		eq("Seitenwechsel: keine inferierten Verkaeufe", 0, r.soldInferred());
	}

	static void discovery() {
		L1ghtsConfig cfg = new L1ghtsConfig();
		MarketService svc = buildScenario(cfg, true);
		List<Opportunity> opps = svc.findFor(10_000_000);
		Opportunity tnt = opps.stream().filter(o -> o.product().equals("minecraft:tnt") && o.type() == Opportunity.Type.CRAFT).findFirst().orElse(null);
		check("TNT-Craft-Meta gefunden", tnt != null, "nicht gefunden; Anzahl " + opps.size());
		if (tnt != null) {
			near("Herstellungskosten/TNT = 5*20 + 4*2", 108, tnt.unitCost(), 1e-9);
			near("Netto-Erloes/TNT (keine Gebuehren)", 150, tnt.unitNet(), 1e-9);
			eq("Menge begrenzt durch Gunpowder-Angebot (512/5)", 102L, tnt.quantity());
			near("Gewinn = 102 * 42", 4284, tnt.profit(), 1e-6);
			near("ROI = 42/108", 38.8889, tnt.roiPct(), 1e-3);
			check("Liquiditaet hoch", tnt.liquidity() > 90, "liq=" + tnt.liquidity());
			check("Schritte vorhanden", tnt.steps().size() >= 3, tnt.steps().toString());
		}
		Opportunity gold = opps.stream().filter(o -> o.product().equals("minecraft:gold_block") && o.type() == Opportunity.Type.CRAFT).findFirst().orElse(null);
		check("Gold-Block: nur theoretisch profitabel, Menge 0", gold != null && gold.quantity() == 0 && gold.warnings().stream().anyMatch(w -> w.contains("THEORETISCH")), gold == null ? "fehlt" : gold.toString());
		if (tnt != null && gold != null) check("Realistische Meta rankt vor Papier-Profit", opps.indexOf(tnt) < opps.indexOf(gold), "Reihenfolge falsch");

		// kleines Budget begrenzt die Menge
		List<Opportunity> small = svc.findFor(5_000);
		Opportunity t2 = small.stream().filter(o -> o.product().equals("minecraft:tnt") && o.type() == Opportunity.Type.CRAFT).findFirst().orElse(null);
		check("Budget 5k: Menge <= 5000*0.9/108 = 41", t2 != null && t2.quantity() == 41, t2 == null ? "fehlt" : "q=" + t2.quantity());
		check("Investment <= Budget", t2 != null && t2.investment() <= 5_000, "");

		// Gebuehren senken den Gewinn exakt
		L1ghtsConfig cfg5 = new L1ghtsConfig();
		cfg5.ahSaleTaxPct = 5;
		MarketService svc5 = buildScenario(cfg5, true);
		Opportunity t5 = svc5.findFor(10_000_000).stream().filter(o -> o.product().equals("minecraft:tnt") && o.type() == Opportunity.Type.CRAFT).findFirst().orElse(null);
		check("5% AH-Steuer: Netto 142,5", t5 != null && Math.abs(t5.unitNet() - 142.5) < 1e-9, t5 == null ? "fehlt" : "net=" + t5.unitNet());

		// ProfitCalc
		ItemMarket m = svc.snapshot().get("minecraft:tnt");
		var routes = ProfitCalc.evalRoutes(m, 108, 64, Fees.from(cfg));
		eq("ProfitCalc: Gewinn/Stack", "2688.0", routes.get(0).profitStack().setScale(1).toPlainString());

		// Budgetplan
		BudgetPlanner.Plan plan = BudgetPlanner.plan(svc.findFor(40_000_000), 40_000_000, cfg);
		check("Plan investiert nicht alles (Reserve 10%)", plan.invested() <= 40_000_000 * 0.9 + 1e-6, "invested=" + plan.invested());
		check("Plan hat Gewinn > 0", plan.expectedProfit() > 0, "profit=" + plan.expectedProfit());
	}

	static void investment() {
		L1ghtsConfig cfg = new L1ghtsConfig();
		MarketService svc = new MarketService(cfg, MarketDb.open(null), RecipeBook.load(null));
		var few = new ArrayList<MarketDb.Point>();
		few.add(new MarketDb.Point(0, 100, 99, 5, 100));
		var a = InvestmentAnalyzer.assess("minecraft:dragon_head", null, few);
		check("Wenig Daten -> keine erfundene Bewertung", a.rating() == Rating.INSUFFICIENT_DATA, a.rating().label);

		var series = new ArrayList<MarketDb.Point>();
		for (int i = 0; i < 48; i++) series.add(new MarketDb.Point(i * 3_600_000L * 2, i < 40 ? 1000 + (i % 3) * 5 : 800, 790, 5, 100));
		ItemMarket cur = new ItemMarket("minecraft:dragon_head", 5, 100, 790, 800, 800, Double.NaN, Double.NaN, 20, 4, 1, true, 100);
		var b = InvestmentAnalyzer.assess("minecraft:dragon_head", cur, series);
		check("Preisabschlag erkannt (ungewoehnlich niedrig)", b.unusuallyLow(), "z=" + b.zScore());
		check("Bewertung ein Kauf-Signal", b.rating() == Rating.BUY || b.rating() == Rating.STRONG_BUY, b.rating().label + " score=" + b.score());
		check("Prognose als Heuristik markiert", b.factors().stream().anyMatch(f -> f.forecast()), "");
	}

	static void ai() throws Exception {
		L1ghtsConfig cfg = new L1ghtsConfig();
		MarketService svc = buildScenario(cfg, true);
		LlmProvider none = new LlmProvider() {
			public boolean isConfigured() { return false; }
			public String describe() { return "-"; }
			public com.l1ghts.client.ai.LlmResponse chat(List<com.l1ghts.client.ai.ChatMessage> m, List<com.l1ghts.client.ai.ToolSpec> t) { throw new UnsupportedOperationException(); }
		};
		L1ghtsAgent agent = new L1ghtsAgent(svc, none);
		check("Chat: Rechnen exakt", agent.ask("64 × 85.000").text().startsWith("64 × 85.000 = 5.440.000"), agent.ask("64 × 85.000").text());
		check("Chat: Prozent", agent.ask("Wie viel Prozent Gewinn sind 15 Millionen auf 40 Millionen?").text().contains("37.5 %"), agent.ask("Wie viel Prozent Gewinn sind 15 Millionen auf 40 Millionen?").text());
		String metas = agent.ask("Was ist momentan die beste Money-Making-Meta?").text();
		check("Chat: Meta nennt TNT mit Zahlen", metas.contains("Tnt") || metas.contains("TNT"), metas);
		String howMany = agent.ask("Wie viel TNT kann ich aus 40 Millionen herstellen?").text();
		check("Chat: TNT aus 40m = 370.370", howMany.contains("370.370"), howMany);
		String dh = agent.ask("Sollte ich momentan Drachenkoepfe kaufen?").text();
		check("Chat: unbekanntes Item wird nicht erfunden", !dh.contains("STRONG BUY") && !dh.contains("Preis"), dh);
		String tool = new MarketTools(svc).execute("calculate", "{\"expression\":\"250*64*12\"}");
		check("Tool calculate", tool.contains("\"result\":\"192000\""), tool);
		String bad = new MarketTools(svc).execute("item_stats", "{\"item\":\"unbekanntes_ding\"}");
		check("Tool meldet fehlende Daten", bad.contains("error"), bad);
		var resp = OpenAiCompatProvider.parse("{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"calculate\",\"arguments\":\"{\\\"expression\\\":\\\"1+1\\\"}\"}}]}}]}");
		check("LLM-Antwort mit Tool-Call geparst", resp.wantsTools() && resp.toolCalls().get(0).name().equals("calculate"), "");
	}

	static void secrets() throws Exception {
		Path dir = Files.createTempDirectory("l1ghts-secret");
		SecretStore s = new SecretStore(dir);
		s.set("sk-test-123");
		check("Key liegt nicht im Klartext auf Platte", !new String(Files.readAllBytes(dir.resolve("api-key.enc"))).contains("sk-test-123"), "Klartext gefunden");
		SecretStore s2 = new SecretStore(dir);
		check("Key lesbar nach Neustart", "sk-test-123".equals(s2.get()) || s2.fromEnvironment(), String.valueOf(s2.get()));
	}
}
