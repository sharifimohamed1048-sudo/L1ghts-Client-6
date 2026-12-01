package com.l1ghts.client.ui.panels;

import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.analysis.ImpactAnalyzer;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.util.List;
import java.util.Locale;

/** Market History: Preis-, Angebots- und Nachfrageentwicklung aus der lokalen Datenbank. */
public final class HistoryPanel extends Panel {
	private static final String[] RANGES = {"24h", "7 Tage", "30 Tage", "Alles"};
	private static final long[] RANGE_MS = {MarketDb.DAY, 7 * MarketDb.DAY, 30 * MarketDb.DAY, 3650 * MarketDb.DAY};
	private static final long[] BUCKET = {600_000L, 3_600_000L, 6 * 3_600_000L, 24 * 3_600_000L};

	private String item;
	private String filter = "";
	private int range = 1;
	private volatile List<MarketDb.Point> series = List.of();
	private volatile List<ImpactAnalyzer.Link> related = List.of();
	private volatile boolean loading;

	public HistoryPanel(L1ghtsScreen scr) {
		super(scr);
	}

	@Override
	public String name() {
		return "Market History";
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
		scr.setInput("");
		load();
	}

	private void load() {
		if (item == null) return;
		loading = true;
		final String id = item;
		final int r = range;
		svc.async(() -> {
			try {
				long now = System.currentTimeMillis();
				series = svc.db.series(id, now - RANGE_MS[r], BUCKET[r]);
				related = ImpactAnalyzer.relatedItems(id, svc.db, svc.recipes, svc.snapshot(), now - RANGE_MS[r], BUCKET[r]);
			} finally {
				loading = false;
			}
		});
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		ui.title("Market History", x, y, Theme.TEXT);
		scr.input(x + w - 240, y - 5, 240, 18, "Item suchen, Enter = anzeigen");
		int cy = y + 18;
		if (item == null || !filter.isBlank()) {
			List<String> m = ItemPick.matches(svc, filter, 14);
			cy += ItemPick.chips(ui, x, cy, w, m, item, this::selectItem);
		}
		if (item == null) {
			ui.text("Item waehlen, um gespeicherte Preis- und Angebotsverlaeufe zu sehen.", x, cy + 4, Theme.FAINT);
			return;
		}
		ui.text(ItemNames.pretty(item), x, cy + 2, Theme.ACCENT_HI);
		int bx = x + w - 4 * 62;
		for (int i = 0; i < RANGES.length; i++) {
			final int idx = i;
			ui.button(bx + i * 62, cy - 2, 58, 16, RANGES[i], i == range, () -> {
				range = idx;
				load();
			});
		}
		var s = series;
		int top = cy + 20;
		if (s.isEmpty()) {
			ui.text(loading ? "lade..." : "Keine gespeicherten Daten in diesem Zeitraum.", x, top, Theme.FAINT);
			return;
		}
		double[] med = s.stream().mapToDouble(MarketDb.Point::median).toArray();
		double[] low = s.stream().mapToDouble(MarketDb.Point::min).toArray();
		double[] units = s.stream().mapToDouble(p -> p.units()).toArray();
		double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
		for (double d : med) {
			min = Math.min(min, d);
			max = Math.max(max, d);
		}
		double ch = ImpactAnalyzer.changePct(s);
		ItemMarket m = svc.snapshot().get(item);
		ui.text(String.format(Locale.ROOT, "%d Messpunkte  |  Median min %s / max %s  |  Aenderung ", s.size(), Money.format(min), Money.format(max)), x, top, Theme.MUTED);
		ui.text(Money.pct(ch), x + ui.tw(String.format(Locale.ROOT, "%d Messpunkte  |  Median min %s / max %s  |  Aenderung ", s.size(), Money.format(min), Money.format(max))), top, Theme.signColor(ch));
		if (m != null && m.hasSales()) ui.textR("Verkaeufe/Tag " + Money.format(m.soldPerDay()) + (m.salesReliable() ? "" : " (kurze Beobachtung)"), x + w - 2, top, Theme.MUTED);

		int chartH = Math.max(50, (h - (top - y) - 90) / 2);
		ui.text("Preis pro Stueck: Median (lila) / guenstigstes Angebot (gruen)", x, top + 14, Theme.FAINT);
		ui.lineChart(x, top + 25, w, chartH, low, Theme.GREEN);
		overlay(ui, x, top + 25, w, chartH, med, low);
		ui.text("Angebotene Menge (Nachfrage-/Angebotsentwicklung)", x, top + 25 + chartH + 6, Theme.FAINT);
		ui.lineChart(x, top + 25 + chartH + 17, w, chartH, units, Theme.AMBER);

		int ry = top + 25 + 2 * chartH + 26;
		if (!related.isEmpty()) {
			ui.text("Marktveraenderungen verwandter Items", x, ry, Theme.MUTED);
			ry += 12;
			for (var l : related) {
				if (ry > y + h - 10) break;
				ui.text(ui.fit(ItemNames.pretty(l.item()) + " – " + l.relation(), w - 90), x, ry, Theme.TEXT);
				ui.textR(Double.isNaN(l.changePct()) ? "keine Historie" : Money.pct(l.changePct()), x + w - 2, ry, Theme.signColor(l.changePct()));
				ry += 11;
			}
		}
	}

	/** Zeichnet die Median-Linie ueber das (nach Minimum skalierte) Diagramm im selben Wertebereich. */
	private void overlay(Ui ui, int x, int y, int w, int h, double[] med, double[] low) {
		double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
		for (double d : low) { lo = Math.min(lo, d); hi = Math.max(hi, d); }
		for (double d : med) { lo = Math.min(lo, d); hi = Math.max(hi, d); }
		if (hi - lo < 1e-9) return;
		int pad = 4, cw = w - 2 * pad, chh = h - 2 * pad;
		for (int px = 0; px < cw && med.length > 1; px++) {
			double idx = px * (med.length - 1) / (double) Math.max(1, cw - 1);
			int i0 = (int) Math.floor(idx), i1 = Math.min(med.length - 1, i0 + 1);
			double val = med[i0] + (med[i1] - med[i0]) * (idx - i0);
			int py = y + pad + (int) Math.round((hi - val) / (hi - lo) * (chh - 1));
			ui.rect(x + pad + px, py, 1, 1, Theme.ACCENT_HI);
		}
	}
}
