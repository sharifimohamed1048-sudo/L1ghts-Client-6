package com.l1ghts.client.analysis;

import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.MarketSnapshot;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.model.Recipe;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Automatische Meta-Suche. Baut aus dem Marktzustand einen Preisgraphen:
 * <ul>
 *   <li>Beschaffung je Item: AH-Kauf, eigener Kaufauftrag oder Crafting (rekursiv, bis maxCraftDepth).</li>
 *   <li>Verkauf je Item: AH, Sell-Preis oder Order beliefern, jeweils nach Gebuehren.</li>
 * </ul>
 * Kandidaten sind Beschaffung -> Verkauf mit positivem Netto-Gewinn. Die Menge wird durch Budget,
 * tatsaechlich angebotene Materialmengen und die beobachtete Nachfrage begrenzt. Nur auf dem Papier
 * profitable Ketten (keine beobachteten Verkaeufe) werden mit Menge 0 gelistet und ans Ende sortiert.
 */
public final class MetaDiscovery {
	private MetaDiscovery() {}

	private enum How { AH_BUY, ORDER_BID, CRAFT }

	private record Child(Plan plan, int qtyPerCraft) {}

	private static final class Plan {
		final String item;
		final double cost;
		final How how;
		final Recipe recipe;
		final double avail;
		final List<Child> kids;
		final int depth;

		Plan(String item, double cost, How how, Recipe recipe, double avail, List<Child> kids, int depth) {
			this.item = item;
			this.cost = cost;
			this.how = how;
			this.recipe = recipe;
			this.avail = avail;
			this.kids = kids;
			this.depth = depth;
		}
	}

	/** Liefert die Preisschwankung (in %) eines Items aus der Historie, oder NaN, wenn unbekannt. */
	public interface VolatilitySource extends ToDoubleFunction<String> {}

	public static List<Opportunity> find(MarketSnapshot snap, RecipeBook book, L1ghtsConfig cfg, double budget, VolatilitySource vol) {
		Fees fees = Fees.from(cfg);
		Map<String, Plan> direct = new HashMap<>();
		for (ItemMarket m : snap.all()) {
			Plan best = null;
			if (m.hasAh()) best = new Plan(m.item(), m.ahLow(), How.AH_BUY, null, m.unitsNearLow(), List.of(), 0);
			if (m.hasOrder()) {
				double c = fees.orderBidCost(m.orderPayout());
				if (best == null || c < best.cost) best = new Plan(m.item(), c, How.ORDER_BID, null, cfg.unknownDepthUnits, List.of(), 0);
			}
			if (best != null) direct.put(m.item(), best);
		}
		Map<String, Plan> best = new HashMap<>(direct);
		for (int round = 1; round <= Math.max(1, cfg.maxCraftDepth); round++) {
			Map<String, Plan> next = new HashMap<>(best);
			for (Recipe r : book.all()) {
				double sum = 0, avail = Double.MAX_VALUE;
				List<Child> kids = new ArrayList<>();
				boolean ok = true;
				for (var in : r.in().entrySet()) {
					Plan p = best.get(in.getKey());
					if (p == null || p.cost <= 0) { ok = false; break; }
					sum += p.cost * in.getValue();
					avail = Math.min(avail, Math.floor(p.avail / in.getValue()) * r.outCount());
					kids.add(new Child(p, in.getValue()));
				}
				if (!ok) continue;
				double unit = sum / r.outCount();
				Plan cur = next.get(r.out());
				if (cur == null || unit < cur.cost - 1e-9) {
					next.put(r.out(), new Plan(r.out(), unit, How.CRAFT, r, avail, kids, round));
				}
			}
			best = next;
		}

		List<Opportunity> out = new ArrayList<>();
		for (ItemMarket m : snap.all()) {
			List<Plan> cands = new ArrayList<>();
			Plan d = direct.get(m.item());
			if (d != null) cands.add(d);
			Plan b = best.get(m.item());
			if (b != null && b.how == How.CRAFT) cands.add(b);
			for (Plan p : cands) evaluate(p, m, snap, cfg, fees, budget, vol, out);
		}
		// Kandidaten aus Items ohne eigene Marktdaten (nur Referenzpreise) sind oben bereits abgedeckt.
		out.sort(Comparator.comparingDouble(Opportunity::score).reversed()
			.thenComparing(Comparator.comparingDouble(Opportunity::unitNet).reversed()));
		return dedupe(out);
	}

	private static List<Opportunity> dedupe(List<Opportunity> in) {
		Map<String, Opportunity> m = new LinkedHashMap<>();
		for (Opportunity o : in) m.putIfAbsent(o.name(), o);
		return new ArrayList<>(m.values());
	}

	private enum Sink { AH, NPC, ORDER }

	private static void evaluate(Plan plan, ItemMarket m, MarketSnapshot snap, L1ghtsConfig cfg, Fees fees,
								 double budget, VolatilitySource vol, List<Opportunity> out) {
		for (Sink sink : Sink.values()) {
			double net;
			switch (sink) {
				case AH -> {
					if (!m.hasAh() || (plan.how == How.AH_BUY)) continue; // gleicher Markt: kein Vorteil
					net = fees.ahNet(m.ahLow());
				}
				case NPC -> {
					if (!m.hasNpc()) continue;
					net = fees.npcNet(m.npcSell());
				}
				default -> {
					if (!m.hasOrder() || plan.how == How.ORDER_BID) continue;
					net = fees.orderNet(m.orderPayout());
				}
			}
			double profitUnit = net - plan.cost;
			if (profitUnit <= 0) continue;

			List<String> warnings = new ArrayList<>();
			double sinkCap;
			String capNote;
			double liq;
			double daysToSell;
			switch (sink) {
				case AH -> {
					if (m.hasSales()) {
						sinkCap = m.soldPerDay() > 0 ? Math.max(1, Math.floor(m.soldPerDay() * cfg.horizonDays)) : 0;
						capNote = String.format("Nachfrage: %.1f Stk/Tag beobachtet (%s)", m.soldPerDay(), m.salesReliable() ? "belastbar" : "kurze Beobachtung <24h");
					} else {
						sinkCap = cfg.unknownDepthUnits;
						capNote = "Nachfrage unbekannt (noch keine Verkaufsdaten), Menge begrenzt auf " + cfg.unknownDepthUnits;
						warnings.add("Keine Verkaufsdaten fuer " + ItemNames.pretty(m.item()) + " – Nachfrage ungeprueft.");
					}
				}
				case NPC -> {
					sinkCap = Double.POSITIVE_INFINITY;
					capNote = "Sell-Shop: kein Mengenlimit angenommen (nicht verifiziert)";
					warnings.add("Sell-Shop-Limit unbekannt – bitte pruefen.");
				}
				default -> {
					sinkCap = cfg.unknownDepthUnits;
					capNote = "Order-Tiefe unbekannt, Menge begrenzt auf " + cfg.unknownDepthUnits;
					warnings.add("Offene Order-Menge unbekannt – Auftrag kann schon erfuellt sein.");
				}
			}
			if (plan.how == How.ORDER_BID) warnings.add("Einkauf per Kaufauftrag: Erfuellung nicht garantiert.");
			if (!fees.confirmed()) warnings.add("Gebuehren/Steuern nicht bestaetigt (Settings) – Gewinn evtl. ueberschaetzt.");

			double supplyCap = Math.min(plan.avail, 1e12);
			double capD = Math.min(supplyCap, sinkCap);
			int outCount = plan.how == How.CRAFT ? plan.recipe.outCount() : 1;
			long marketCap = (long) (Math.floor(capD / outCount) * outCount);
			double usable = budget * (1 - cfg.reservePct / 100.0);
			long qtyBudget = (long) (Math.floor(Math.floor(usable / plan.cost) / outCount) * outCount);
			long qty = Math.max(0, Math.min(qtyBudget, marketCap));
			boolean paper = marketCap <= 0;

			switch (sink) {
				case AH -> {
					liq = m.hasSales() ? Liquidity.scoreAh(m, Math.max(1, qty)) : Double.NaN;
					daysToSell = m.hasSales() ? Liquidity.daysToSellAh(m, Math.max(1, qty)) : Double.NaN;
				}
				case NPC -> { liq = 95; daysToSell = 0; }
				default -> { liq = 60; daysToSell = Double.NaN; }
			}

			double risk = risk(plan, m, sink, liq, cfg, vol, snap.ts);
			BigDecimal q = BigDecimal.valueOf(qty);
			BigDecimal invest = BigDecimal.valueOf(plan.cost).multiply(q);
			BigDecimal revenue = BigDecimal.valueOf(net).multiply(q);
			BigDecimal profit = revenue.subtract(invest);
			double roi = plan.cost > 0 ? profitUnit / plan.cost * 100 : 0;
			double pj = profit.doubleValue();
			double liqF = Double.isNaN(liq) ? 0.25 : liq / 100.0;
			double score = paper ? 0 : pj * (0.3 + 0.7 * liqF) * (1 - 0.5 * risk / 100.0);
			if (paper) warnings.add("NUR THEORETISCH profitabel: es werden keine Verkaeufe beobachtet bzw. keine Menge verfuegbar.");
			if (!paper && qty > 0 && plan.how != How.CRAFT && qty > m.unitsNearLow() * 0.8 && m.unitsNearLow() > 0)
				warnings.add("Grosse Menge im Verhaeltnis zum Angebot – Preis steigt beim Kaufen.");
			if (!paper && sink == Sink.AH && m.listings() > 0 && qty > m.units())
				warnings.add("Verkaufsmenge uebersteigt das aktuelle AH-Angebot – Preis faellt beim Verkaufen.");

			String name = nameOf(plan, m, sink);
			List<String> steps = steps(plan, m, sink, Math.max(qty, 1), net);
			out.add(new Opportunity(name, plan.how == How.CRAFT ? Opportunity.Type.CRAFT : Opportunity.Type.FLIP,
				m.item(), qty, invest.doubleValue(), revenue.doubleValue(), pj, roi, plan.cost, net, liq, risk,
				daysToSell, capNote, steps, warnings, score, marketCap));
		}
	}

	private static double risk(Plan plan, ItemMarket m, Sink sink, double liq, L1ghtsConfig cfg, VolatilitySource vol, long now) {
		double r = 10;
		double v = vol == null ? Double.NaN : vol.applyAsDouble(m.item());
		r += Double.isNaN(v) ? 15 : Math.min(40, v * 1.5);
		if (m.listings() > 0 && m.listings() < 3) r += 10;
		r += Double.isNaN(liq) ? 10 : (100 - liq) * 0.25;
		r += plan.depth * 5;
		if (sink != Sink.NPC && sink != Sink.AH) r += 10;
		if (plan.how == How.ORDER_BID) r += 10;
		long age = now - m.lastSeenTs();
		if (m.lastSeenTs() > 0 && age > cfg.maxDataAgeMinutes * 30_000L) r += 10;
		return Stats.clamp(r, 0, 100);
	}

	private static String nameOf(Plan plan, ItemMarket m, Sink sink) {
		String product = ItemNames.pretty(m.item());
		String route = sink == Sink.AH ? "AH" : sink == Sink.NPC ? "Sell" : "Order";
		if (plan.how == How.CRAFT) {
			Map<String, Double> leaves = new LinkedHashMap<>();
			collect(plan, 1, leaves, new ArrayList<>(), new ArrayList<>());
			StringBuilder b = new StringBuilder();
			for (String k : leaves.keySet()) {
				if (b.length() > 0) b.append(" + ");
				b.append(ItemNames.pretty(k));
			}
			return "Craft " + product + " (" + b + ") -> " + route;
		}
		return "Flip " + product + ": " + (plan.how == How.AH_BUY ? "AH" : "Order") + " kaufen -> " + route;
	}

	private record Leaf(String item, How how, double unitCost) {}

	private static void collect(Plan p, double mult, Map<String, Double> leaves, List<Leaf> leafInfo, List<String> crafts) {
		if (p.how == How.CRAFT) {
			double crafts_n = mult / p.recipe.outCount();
			List<String> parts = new ArrayList<>();
			for (var e : p.recipe.in().entrySet()) parts.add(fmt(e.getValue() * crafts_n) + "x " + ItemNames.pretty(e.getKey()));
			// Kinder zuerst, damit die Reihenfolge der Schritte stimmt
			for (Child c : p.kids) collect(c.plan, crafts_n * c.qtyPerCraft, leaves, leafInfo, crafts);
			crafts.add("Crafte " + fmt(crafts_n) + "x " + ItemNames.pretty(p.item) + " (" + String.join(", ", parts) + " -> " + fmt(mult) + " Stk)");
		} else {
			leaves.merge(p.item, mult, Double::sum);
			leafInfo.add(new Leaf(p.item, p.how, p.cost));
		}
	}

	private static String fmt(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
	}

	private static List<String> steps(Plan plan, ItemMarket m, Sink sink, long qty, double net) {
		List<String> steps = new ArrayList<>();
		Map<String, Double> leaves = new LinkedHashMap<>();
		List<Leaf> info = new ArrayList<>();
		List<String> crafts = new ArrayList<>();
		collect(plan, qty, leaves, info, crafts);
		Map<String, Leaf> byItem = new HashMap<>();
		for (Leaf l : info) byItem.put(l.item, l);
		for (var e : leaves.entrySet()) {
			Leaf l = byItem.get(e.getKey());
			String src = l.how == How.AH_BUY ? "im Auction House" : "per Kaufauftrag";
			steps.add("Kaufe " + fmt(Math.ceil(e.getValue())) + "x " + ItemNames.pretty(e.getKey()) + " " + src + " (ca. " + Money.format(l.unitCost) + " je Stk)");
		}
		steps.addAll(crafts);
		String route = sink == Sink.AH ? "im Auction House einstellen" : sink == Sink.NPC ? "an den Sell-Shop verkaufen" : "offene Orders beliefern";
		steps.add("Verkaufe " + qty + "x " + ItemNames.pretty(m.item()) + " (" + route + ", netto ca. " + Money.format(net) + " je Stk)");
		return steps;
	}
}
