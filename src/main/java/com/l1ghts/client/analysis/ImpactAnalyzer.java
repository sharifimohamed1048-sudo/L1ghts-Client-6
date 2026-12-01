package com.l1ghts.client.analysis;

import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.MarketSnapshot;
import com.l1ghts.client.model.Recipe;
import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.util.ItemNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Zusammenhaenge zwischen Items: Rezept-Abhaengigkeiten und Preiskorrelationen (nur aus Daten). */
public final class ImpactAnalyzer {
	private ImpactAnalyzer() {}

	public record Link(String item, String relation, double changePct, double correlation, String text) {}

	/** Prozentuale Preisaenderung ueber die Historie (erster vs. letzter Punkt), NaN wenn unbekannt. */
	public static double changePct(List<MarketDb.Point> s) {
		if (s.size() < 2 || s.get(0).median() <= 0) return Double.NaN;
		return (s.get(s.size() - 1).median() - s.get(0).median()) / s.get(0).median() * 100;
	}

	public static double correlation(List<MarketDb.Point> a, List<MarketDb.Point> b, long bucketMs) {
		Map<Long, Double> mb = new java.util.HashMap<>();
		for (var p : b) mb.put(p.ts() / bucketMs, p.median());
		List<Double> xs = new ArrayList<>(), ys = new ArrayList<>();
		for (var p : a) {
			Double v = mb.get(p.ts() / bucketMs);
			if (v != null) { xs.add(p.median()); ys.add(v); }
		}
		return Stats.pearson(xs.stream().mapToDouble(Double::doubleValue).toArray(), ys.stream().mapToDouble(Double::doubleValue).toArray());
	}

	/**
	 * Welche Items haengen per Rezept mit {@code item} zusammen und wie haben sich deren Preise entwickelt?
	 * Beispiel: Gunpowder faellt -> TNT-Herstellung wird billiger.
	 */
	public static List<Link> relatedItems(String item, MarketDb db, RecipeBook book, MarketSnapshot snap, long sinceTs, long bucketMs) {
		List<Link> out = new ArrayList<>();
		List<MarketDb.Point> self = db.series(item, sinceTs, bucketMs);
		for (Recipe r : book.using(item)) {
			List<MarketDb.Point> other = db.series(r.out(), sinceTs, bucketMs);
			double corr = correlation(self, other, bucketMs);
			out.add(new Link(r.out(), "Produkt (benoetigt " + ItemNames.pretty(item) + ")", changePct(other), corr,
				"Wird aus " + ItemNames.pretty(item) + " hergestellt: Aenderung des Einkaufspreises wirkt direkt auf die Herstellungskosten."));
		}
		for (Recipe r : book.producing(item)) {
			for (String ing : r.in().keySet()) {
				List<MarketDb.Point> other = db.series(ing, sinceTs, bucketMs);
				double corr = correlation(self, other, bucketMs);
				out.add(new Link(ing, "Zutat (fuer " + ItemNames.pretty(item) + ")", changePct(other), corr,
					"Zutat im Rezept von " + ItemNames.pretty(item) + "."));
			}
		}
		return out;
	}

	/** Alle Items, die unter ihrem historischen Durchschnitt angeboten werden (nur mit Historie). */
	public static List<String[]> belowAverage(MarketSnapshot snap, MarketDb db, long sinceTs, long bucketMs, double minDropPct, int limit) {
		List<double[]> tmp = new ArrayList<>();
		List<String> ids = new ArrayList<>();
		for (ItemMarket m : snap.all()) {
			if (!m.hasAh()) continue;
			List<MarketDb.Point> s = db.series(m.item(), sinceTs, bucketMs);
			if (s.size() < InvestmentAnalyzer.MIN_POINTS) continue;
			double mean = Stats.mean(s.stream().mapToDouble(MarketDb.Point::median).toArray());
			if (mean <= 0) continue;
			double drop = (mean - m.ahLow()) / mean * 100;
			if (drop >= minDropPct) {
				ids.add(m.item());
				tmp.add(new double[]{drop, m.ahLow(), mean, s.size()});
			}
		}
		List<Integer> idx = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) idx.add(i);
		idx.sort((a, b) -> Double.compare(tmp.get(b)[0], tmp.get(a)[0]));
		List<String[]> out = new ArrayList<>();
		for (int i : idx) {
			if (out.size() >= limit) break;
			double[] t = tmp.get(i);
			out.add(new String[]{ids.get(i), String.format(java.util.Locale.ROOT, "%.1f", t[0]), String.valueOf(t[1]), String.valueOf(t[2]), String.valueOf((int) t[3])});
		}
		return out;
	}
}
