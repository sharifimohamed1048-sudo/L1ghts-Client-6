package com.l1ghts.client.ui.panels;

import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.util.Money;

/** Gemeinsame Formatierung fuer Meta-Tabellen. */
final class OppFormat {
	private OppFormat() {}

	static String liq(Opportunity o) {
		return Double.isNaN(o.liquidity()) ? "?" : String.format(java.util.Locale.ROOT, "%.0f", o.liquidity());
	}

	static int liqColor(Opportunity o) {
		double l = o.liquidity();
		return Double.isNaN(l) ? Theme.FAINT : l >= 75 ? Theme.GREEN : l >= 40 ? Theme.AMBER : Theme.RED;
	}

	static int riskColor(Opportunity o) {
		return o.risk() < 30 ? Theme.GREEN : o.risk() < 60 ? Theme.AMBER : Theme.RED;
	}

	static String time(Opportunity o) {
		double d = o.daysToSell();
		if (Double.isNaN(d)) return "?";
		if (d <= 0) return "sofort";
		if (Double.isInfinite(d)) return "nie";
		if (d < 1) return String.format(java.util.Locale.ROOT, "%.0f h", d * 24);
		return String.format(java.util.Locale.ROOT, "%.1f d", d);
	}

	static String money(double v) {
		return Money.format(v);
	}
}
