package com.l1ghts.client.analysis;

import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.Rating;
import com.l1ghts.client.storage.MarketDb;

import java.util.ArrayList;
import java.util.List;

/**
 * Investment-Bewertung auf Basis tatsaechlich gespeicherter Preishistorie. Ohne ausreichende Historie
 * (Standard: mindestens 6 Messpunkte ueber mindestens 24 Stunden) wird KEINE Bewertung erfunden.
 * Die "Prognose" ist eine einfache Heuristik (Mittelwert-Rueckkehr + Trend) und klar als solche markiert.
 */
public final class InvestmentAnalyzer {
	public static final int MIN_POINTS = 6;
	public static final double MIN_HISTORY_DAYS = 1.0;

	private InvestmentAnalyzer() {}

	/** Ein Einflussfaktor. impact in Score-Punkten (+ guenstig fuer Kauf), forecast=true markiert Heuristik. */
	public record Factor(String name, double impact, String text, boolean forecast) {}

	public record Assessment(String item, Rating rating, double score, double currentPrice, double meanPrice, double zScore,
							 double slopePctPerDay, double volatilityPct, double liquidity, double supplyChangePct,
							 int dataPoints, double historyDays, List<Factor> factors,
							 double forecastReturnPct, double forecastLowPct, double forecastHighPct, double forecastDays,
							 double risk, boolean unusuallyLow, boolean unusuallyHigh, List<String> warnings, String summary) {}

	public static Assessment assess(String item, ItemMarket m, List<MarketDb.Point> series) {
		List<String> warnings = new ArrayList<>();
		int n = series.size();
		double days = n < 2 ? 0 : (series.get(n - 1).ts() - series.get(0).ts()) / (double) MarketDb.DAY;
		if (n < MIN_POINTS || days < MIN_HISTORY_DAYS) {
			String why = "Nur " + n + " Messpunkt(e) ueber " + String.format(java.util.Locale.ROOT, "%.1f", days)
				+ " Tag(e). Benoetigt: mindestens " + MIN_POINTS + " Punkte ueber " + (int) MIN_HISTORY_DAYS + " Tag(e). Weiter Marktdaten sammeln.";
			return new Assessment(item, Rating.INSUFFICIENT_DATA, Double.NaN, m == null ? Double.NaN : m.ahMedian(), Double.NaN, Double.NaN,
				Double.NaN, Double.NaN, Double.NaN, Double.NaN, n, days, List.of(), Double.NaN, Double.NaN, Double.NaN, 0,
				Double.NaN, false, false, List.of(why), "Keine Bewertung moeglich: " + why);
		}
		double[] price = series.stream().mapToDouble(MarketDb.Point::median).toArray();
		double[] x = series.stream().mapToDouble(p -> (p.ts() - series.get(0).ts()) / (double) MarketDb.DAY).toArray();
		double mean = Stats.mean(price), std = Stats.std(price);
		double current = m != null && m.hasAh() ? m.ahMedian() : price[price.length - 1];
		double z = std > 0 ? (current - mean) / std : 0;
		double slopePct = mean > 0 ? Stats.slope(x, price) / mean * 100 : 0;
		double vol = mean > 0 && Stats.ok(std) ? std / mean * 100 : 0;
		// Angebotsentwicklung: erste vs. zweite Haelfte der Historie
		double supplyChange = Double.NaN;
		if (n >= 4) {
			double a = 0, b = 0;
			int h = n / 2;
			for (int i = 0; i < h; i++) a += series.get(i).units();
			for (int i = h; i < n; i++) b += series.get(i).units();
			a /= h;
			b /= (n - h);
			if (a > 0) supplyChange = (b - a) / a * 100;
		}
		double liq = m == null ? Double.NaN : Liquidity.scoreAh(m, 64);

		List<Factor> f = new ArrayList<>();
		double value = Stats.clamp(-z * 20, -40, 40);
		f.add(new Factor("Preisniveau", value, String.format(java.util.Locale.ROOT,
			"Aktuell %.0f vs. Durchschnitt %.0f (z=%.2f): %s", current, mean, z, z < -1 ? "ungewoehnlich niedrig" : z > 1 ? "ungewoehnlich hoch" : "im ueblichen Bereich"), false));
		double mom = Stats.clamp(slopePct * 4, -20, 20);
		f.add(new Factor("Trend", mom, String.format(java.util.Locale.ROOT, "Historischer Trend %+.2f%% pro Tag", slopePct), false));
		double liqImpact = Double.isNaN(liq) ? 0 : (liq - 50) * 0.4;
		f.add(new Factor("Liquiditaet", liqImpact, Double.isNaN(liq) ? "Verkaufsaktivitaet unbekannt (keine Verkaufsdaten)" : String.format(java.util.Locale.ROOT, "Liquiditaet %.0f/100 (%s)", liq, Liquidity.label(liq)), false));
		double volImpact = -Math.min(25, vol);
		f.add(new Factor("Volatilitaet", volImpact, String.format(java.util.Locale.ROOT, "Preisschwankung %.1f%% (Std/Mittel)", vol), false));
		double supImpact = Double.isNaN(supplyChange) ? 0 : -Stats.clamp(supplyChange * 0.15, -10, 10);
		f.add(new Factor("Angebot", supImpact, Double.isNaN(supplyChange) ? "Angebotsentwicklung nicht ermittelbar" : String.format(java.util.Locale.ROOT, "Angebotene Menge %+.0f%% (Historie, 2. vs. 1. Haelfte)", supplyChange), false));

		double score = value + mom + liqImpact + volImpact + supImpact;
		Rating r = score >= 40 ? Rating.STRONG_BUY : score >= 15 ? Rating.BUY : score > -15 ? Rating.HOLD : score > -40 ? Rating.SELL : Rating.AVOID;
		if (!Double.isNaN(liq) && liq < 10 && r.ordinal() < Rating.SELL.ordinal()) {
			r = Rating.AVOID;
			warnings.add("Kaum Verkaeufe beobachtet: Kapital koennte lange gebunden bleiben.");
		}
		if (vol > 40) {
			if (r == Rating.STRONG_BUY) r = Rating.BUY;
			warnings.add("Sehr hohe Preisschwankung (" + String.format(java.util.Locale.ROOT, "%.0f", vol) + "%).");
		}
		if (Double.isNaN(liq)) warnings.add("Keine Verkaufsdaten: Nachfrage kann nicht bewertet werden.");
		if (days < 3) warnings.add("Kurze Historie (" + String.format(java.util.Locale.ROOT, "%.1f", days) + " Tage): Bewertung unsicher.");

		// Heuristische Prognose (kein Datenpunkt!)
		double horizon = 7;
		double reversion = mean > 0 ? 0.5 * (mean - current) / current * 100 : 0;
		double expected = reversion + slopePct * horizon * 0.5;
		double band = 1.5 * vol * Math.sqrt(horizon / Math.max(1, days));
		f.add(new Factor("Prognose (Heuristik)", 0, String.format(java.util.Locale.ROOT,
			"Erwartete Aenderung in %d Tagen ca. %+.1f%% (Bandbreite %+.1f%% bis %+.1f%%) – Schaetzung, keine Garantie",
			(int) horizon, expected, expected - band, expected + band), true));

		double risk = Stats.clamp(vol * 2 + (Double.isNaN(liq) ? 20 : (100 - liq) * 0.3) + (m != null && m.listings() < 3 ? 10 : 0) + (days < 3 ? 10 : 0), 0, 100);
		String summary = String.format(java.util.Locale.ROOT, "%s: %s (Score %.0f, Risiko %.0f/100). Basis: %d Messpunkte ueber %.1f Tage.",
			item, r.label, score, risk, n, days);
		return new Assessment(item, r, score, current, mean, z, slopePct, vol, liq, supplyChange, n, days, f,
			expected, expected - band, expected + band, horizon, risk, z < -1.5, z > 1.5, warnings, summary);
	}
}
