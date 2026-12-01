package com.l1ghts.client.ui.panels;

import com.l1ghts.client.analysis.ImpactAnalyzer;
import com.l1ghts.client.analysis.InvestmentAnalyzer;
import com.l1ghts.client.model.Rating;
import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.util.List;
import java.util.Locale;

/** Investment-Analyzer: STRONG BUY ... AVOID, begruendet mit tatsaechlicher Historie. */
public final class InvestmentsPanel extends Panel {
	private String item;
	private String filter = "";
	private volatile InvestmentAnalyzer.Assessment assessment;
	private volatile double[] prices = new double[0];
	private volatile List<ImpactAnalyzer.Link> related = List.of();
	private volatile boolean loading;

	public InvestmentsPanel(L1ghtsScreen scr) {
		super(scr);
	}

	@Override
	public String name() {
		return "Investments";
	}

	@Override
	public void onInput(String text) {
		filter = text;
	}

	@Override
	public void onEnter() {
		String id = ItemNames.resolve(scr.inputText(), svc.knownItems());
		if (id != null) selectItem(id);
	}

	@Override
	public void selectItem(String id) {
		item = id;
		assessment = null;
		prices = new double[0];
		related = List.of();
		loading = true;
		scr.setInput("");
		svc.async(() -> {
			try {
				long now = System.currentTimeMillis();
				var s = svc.db.series(id, now - 30 * MarketDb.DAY, 3_600_000L);
				prices = s.stream().mapToDouble(MarketDb.Point::median).toArray();
				assessment = svc.assess(id);
				related = ImpactAnalyzer.relatedItems(id, svc.db, svc.recipes, svc.snapshot(), now - 14 * MarketDb.DAY, 3_600_000L);
			} finally {
				loading = false;
			}
		});
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		ui.title("Investment Analyzer", x, y, Theme.TEXT);
		scr.input(x + w - 240, y - 5, 240, 18, "Item suchen, Enter = analysieren");
		int cy = y + 18;
		if (item == null || !filter.isBlank()) {
			List<String> m = ItemPick.matches(svc, filter, 14);
			cy += ItemPick.chips(ui, x, cy, w, m, item, this::selectItem);
			if (m.isEmpty()) ui.text("Keine Treffer im aktuellen Markt.", x, cy, Theme.FAINT);
		}
		if (item == null) {
			ui.text("Item waehlen oder suchen (z.B. dragon_head). Bewertung basiert nur auf gespeicherter Historie.", x, cy + 4, Theme.FAINT);
			return;
		}
		var a = assessment;
		ui.card(x, cy, w, 44);
		ui.text(ItemNames.pretty(item), x + 10, cy + 8, Theme.TEXT);
		if (a == null) {
			ui.text(loading ? "analysiere..." : "keine Daten", x + 10, cy + 24, Theme.FAINT);
			return;
		}
		String rl = a.rating().label;
		ui.badge(rl, x + w - ui.badgeWidth(rl) - 10, cy + 8, Theme.ratingColor(rl));
		if (a.rating() == Rating.INSUFFICIENT_DATA) {
			ui.text(ui.fit(a.summary(), w - 20), x + 10, cy + 26, Theme.AMBER);
			return;
		}
		ui.text(String.format(Locale.ROOT, "Score %.0f  |  Risiko %.0f/100  |  aktuell %s  |  Schnitt %s  |  %d Punkte / %.1f Tage",
			a.score(), a.risk(), Money.format(a.currentPrice()), Money.format(a.meanPrice()), a.dataPoints(), a.historyDays()), x + 10, cy + 26, Theme.MUTED);
		if (a.unusuallyLow()) ui.badge("ungewoehnlich niedrig", x + 130, cy + 5, Theme.GREEN);
		if (a.unusuallyHigh()) ui.badge("ungewoehnlich hoch", x + 130, cy + 5, Theme.RED);

		int top = cy + 52;
		int chartW = (w - 8) / 2;
		ui.text("Preisverlauf (Median, 30 Tage)", x, top, Theme.MUTED);
		ui.lineChart(x, top + 12, chartW, 70, prices, Theme.ACCENT_HI);
		ui.text("Einflussfaktoren (Score-Beitrag)", x + chartW + 8, top, Theme.MUTED);
		int fy = top + 14;
		for (var f : a.factors()) {
			if (f.forecast()) continue;
			ui.text(f.name(), x + chartW + 8, fy, Theme.TEXT);
			ItemPick.ratingBar(ui, x + chartW + 90, fy + 2, chartW - 130, f.impact(), 40);
			ui.textR(String.format(Locale.ROOT, "%+.0f", f.impact()), x + w - 2, fy, Theme.signColor(f.impact()));
			fy += 13;
		}
		int ty = top + 90;
		for (var f : a.factors()) {
			if (ty > y + h - 36) break;
			ui.text(ui.fit((f.forecast() ? "PROGNOSE (Heuristik): " : "Messung: ") + f.text(), w), x, ty, f.forecast() ? Theme.AMBER : Theme.MUTED);
			ty += 11;
		}
		for (String s : a.warnings()) {
			if (ty > y + h - 24) break;
			ui.text(ui.fit("! " + s, w), x, ty, Theme.AMBER);
			ty += 11;
		}
		if (!related.isEmpty() && ty < y + h - 24) {
			ty += 4;
			ui.text("Verwandte Items", x, ty, Theme.MUTED);
			ty += 12;
			for (var l : related) {
				if (ty > y + h - 12) break;
				String ch = Double.isNaN(l.changePct()) ? "keine Historie" : Money.pct(l.changePct());
				ui.text(ui.fit(ItemNames.pretty(l.item()) + " – " + l.relation(), w - 90), x, ty, Theme.TEXT);
				ui.textR(ch, x + w - 2, ty, Theme.signColor(l.changePct()));
				ty += 11;
			}
		}
	}
}
