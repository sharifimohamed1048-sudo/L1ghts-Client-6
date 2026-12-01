package com.l1ghts.client.analysis;

import com.l1ghts.client.model.ItemMarket;

/** Liquiditaet: wie realistisch laesst sich eine Menge verkaufen? Basis sind nur beobachtete Verkaeufe. */
public final class Liquidity {
	private Liquidity() {}

	/** Geschaetzte Tage, um qty Stueck im Auction House zu verkaufen. NaN = unbekannt, Infinity = keine beobachteten Verkaeufe. */
	public static double daysToSellAh(ItemMarket m, double qty) {
		if (!m.hasSales()) return Double.NaN;
		if (m.soldPerDay() <= 0) return Double.POSITIVE_INFINITY;
		return qty / m.soldPerDay();
	}

	/** 0..100. NaN, wenn keine Verkaufsdaten vorliegen. */
	public static double scoreAh(ItemMarket m, double qty) {
		double d = daysToSellAh(m, qty);
		if (Double.isNaN(d)) return Double.NaN;
		if (Double.isInfinite(d)) return 0;
		return 100 * Stats.clamp(1 - Math.log1p(d) / Math.log1p(30), 0, 1);
	}

	/** Grobe Einstufung der Verkaufsaktivitaet fuer die Anzeige. */
	public static String label(double score) {
		if (Double.isNaN(score)) return "unbekannt";
		if (score >= 75) return "hoch";
		if (score >= 40) return "mittel";
		if (score > 0) return "niedrig";
		return "keine Verkaeufe beobachtet";
	}
}
