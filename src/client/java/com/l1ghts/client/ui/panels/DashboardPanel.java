package com.l1ghts.client.ui.panels;

import com.l1ghts.client.analysis.ImpactAnalyzer;
import com.l1ghts.client.analysis.InvestmentAnalyzer;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.storage.MarketDb;
import com.l1ghts.client.ui.Icons;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DashboardPanel extends Panel {
	private record Line(String left, String right, int color, String item) {}

	private record Data(List<Opportunity> metas, List<Line> invest, List<Line> movers, List<Line> chances, long at) {}

	private volatile Data data = new Data(List.of(), List.of(), List.of(), List.of(), 0);
	private volatile boolean loading;

	public DashboardPanel(L1ghtsScreen scr) {
		super(scr);
	}

	@Override
	public String name() {
		return "Dashboard";
	}

	@Override
	public void onShow() {
		if (loading || System.currentTimeMillis() - data.at() < 20_000) return;
		loading = true;
		svc.async(() -> {
			try {
				data = compute();
			} catch (RuntimeException e) {
				com.l1ghts.client.L1ghts.LOG.warn("Dashboard: {}", e.toString());
			} finally {
				loading = false;
			}
		});
	}

	private Data compute() {
		long now = System.currentTimeMillis();
		var snap = svc.snapshot();
		List<Opportunity> metas = new ArrayList<>();
		for (Opportunity o : svc.opportunities()) {
			if (o.quantity() > 0) metas.add(o);
			if (metas.size() >= 10) break;
		}
		List<ItemMarket> items = new ArrayList<>();
		for (ItemMarket m : snap.all()) if (m.hasAh()) items.add(m);
		items.sort(Comparator.comparingLong(ItemMarket::units).reversed());
		if (items.size() > 200) items = items.subList(0, 200);

		List<double[]> mov = new ArrayList<>();
		List<String> movIds = new ArrayList<>();
		List<Object[]> inv = new ArrayList<>();
		for (ItemMarket m : items) {
			var s = svc.db.series(m.item(), now - MarketDb.DAY, 600_000L);
			double ch = ImpactAnalyzer.changePct(s);
			if (!Double.isNaN(ch)) {
				mov.add(new double[]{ch});
				movIds.add(m.item());
			}
			var a = svc.assess(m.item());
			if (a.rating() != com.l1ghts.client.model.Rating.INSUFFICIENT_DATA) inv.add(new Object[]{m.item(), a});
		}
		List<Line> movers = new ArrayList<>();
		List<Integer> idx = new ArrayList<>();
		for (int i = 0; i < mov.size(); i++) idx.add(i);
		idx.sort((a, b) -> Double.compare(Math.abs(mov.get(b)[0]), Math.abs(mov.get(a)[0])));
		for (int i : idx) {
			if (movers.size() >= 10) break;
			double ch = mov.get(i)[0];
			movers.add(new Line(ItemNames.pretty(movIds.get(i)), Money.pct(ch), Theme.signColor(ch), movIds.get(i)));
		}
		inv.sort((a, b) -> Double.compare(((InvestmentAnalyzer.Assessment) b[1]).score(), ((InvestmentAnalyzer.Assessment) a[1]).score()));
		List<Line> invest = new ArrayList<>();
		for (Object[] o : inv) {
			if (invest.size() >= 10) break;
			var a = (InvestmentAnalyzer.Assessment) o[1];
			invest.add(new Line(ItemNames.pretty((String) o[0]), a.rating().label, Theme.ratingColor(a.rating().label), (String) o[0]));
		}
		List<Line> chances = new ArrayList<>();
		for (String[] s : ImpactAnalyzer.belowAverage(snap, svc.db, now - 30 * MarketDb.DAY, 3_600_000L, 8, 10)) {
			chances.add(new Line(ItemNames.pretty(s[0]), "-" + s[1] + "%", Theme.GREEN, s[0]));
		}
		return new Data(metas, invest, movers, chances, now);
	}

	@Override
	public void refreshView() {
		Data d = data;
		data = new Data(d.metas(), d.invest(), d.movers(), d.chances(), 0);
		onShow();
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		Data d = data;
		var snap = svc.snapshot();
		int tracked = 0;
		for (ItemMarket m : snap.all()) if (m.hasAh()) tracked++;
		var counts = svc.db.counts();

		// Kopf: Titel, Untertitel, Warn-Pille
		ui.title("Dashboard", x, y, Theme.TEXT);
		ui.text(loading ? "Aktualisiere ..." : "Deine Markt-Übersicht auf einen Blick.", x, y + 13, Theme.MUTED);
		if (!svc.cfg.feesConfirmed) {
			String t = "Gebühren nicht bestätigt";
			int pw = ui.tw(t) + 30, ph = 18, px = x + w - pw, py = y + 1;
			boolean hv = ui.hover(px, py, pw, ph);
			ui.pill(px, py, pw, ph, hv ? 0xFF3A2C27 : Theme.WARN_BG, Theme.WARN_BORDER);
			ui.icon(Icons.WARN, px + 8, py + 4, Theme.AMBER);
			ui.text(t, px + 23, py + 5, Theme.AMBER);
			ui.hit(px, py, pw, ph, () -> scr.selectTab(L1ghtsScreen.TAB_SETTINGS));
		}

		// Kennzahlen
		int gap = 8, sy = y + 32, sh = 32;
		int cardW = (w - 3 * gap) / 4;
		double best = d.metas().isEmpty() ? Double.NaN : d.metas().get(0).profit();
		boolean ai = com.l1ghts.client.L1ghts.agent.hasModel();
		stat(ui, x, sy, cardW, sh, Icons.CUBE, "Items tracked", String.valueOf(tracked), Theme.TEXT);
		stat(ui, x + (cardW + gap), sy, cardW, sh, Icons.BOLT, "Scans / Punkte", counts.scans() + " / " + counts.observations(), Theme.TEXT);
		stat(ui, x + 2 * (cardW + gap), sy, cardW, sh, Icons.STAR, "Best Meta", Double.isNaN(best) ? "–" : Money.format(best), Double.isNaN(best) ? Theme.TEXT : Theme.GREEN);
		stat(ui, x + 3 * (cardW + gap), sy, cardW, sh, Icons.SPARKLE, "L1ghts AI", ai ? "Modell aktiv" : "Bereit", Theme.TEXT);

		// 2x2 Listen
		int top = sy + sh + gap;
		int colW = (w - gap) / 2, rowH = (h - (top - y) - gap) / 2;
		listCard(ui, x, top, colW, rowH, Icons.TROPHY, "Top 10 Profitable Metas", "Meta", "Profit",
			d.metas().stream().map(o -> new Line(o.name(), "+" + Money.format(o.profit()), Theme.GREEN, null)).toList(), Icons.BARS, L1ghtsScreen.TAB_META);
		listCard(ui, x + colW + gap, top, colW, rowH, Icons.TREND, "Top 10 Investments", "Item", "Bewertung", d.invest(), Icons.BARS, L1ghtsScreen.TAB_INVESTMENTS);
		listCard(ui, x, top + rowH + gap, colW, rowH, Icons.CLOCK, "Größte Preisänderungen", "Item", "Änderung 24h", d.movers(), Icons.TREND, L1ghtsScreen.TAB_HISTORY);
		listCard(ui, x + colW + gap, top + rowH + gap, colW, rowH, Icons.BULB, "Neue Marktchancen", "Item", "Unter Ø", d.chances(), Icons.SPARKLE, L1ghtsScreen.TAB_INVESTMENTS);
	}

	private void stat(Ui ui, int x, int y, int w, int h, Icons.Icon icon, String label, String value, int color) {
		ui.card(x, y, w, h);
		ui.icon(icon, x + 8, y + (h - 11) / 2, Theme.ACCENT_HI);
		ui.text(ui.fit(label, w - 30), x + 25, y + 6, Theme.MUTED);
		ui.title(ui.fit(value, w - 30), x + 25, y + 18, color);
	}

	private void listCard(Ui ui, int x, int y, int w, int h, Icons.Icon icon, String title, String colA, String colB, List<Line> lines, Icons.Icon emptyIcon, int openTab) {
		ui.card(x, y, w, h);
		boolean hvAll = ui.hover(x, y, w, 20);
		ui.icon(icon, x + 8, y + 5, Theme.ACCENT_HI);
		ui.title(ui.fit(title, w - 50), x + 24, y + 6, Theme.TEXT);
		ui.icon(Icons.CHEVRON, x + w - 14, y + 7, hvAll ? Theme.TEXT : Theme.MUTED);
		ui.hit(x, y, w, 20, () -> scr.selectTab(openTab));
		ui.rect(x + 1, y + 20, w - 2, 1, Theme.BORDER);
		ui.text("#", x + 8, y + 25, Theme.FAINT);
		ui.text(colA, x + 24, y + 25, Theme.FAINT);
		ui.textR(colB, x + w - 8, y + 25, Theme.FAINT);
		int ry = y + 38, max = Math.max(0, (h - 42) / 12);
		if (lines.isEmpty()) {
			int cy = y + 21 + (h - 21) / 2;
			ui.icon(emptyIcon, x + w / 2 - 5, cy - 12, Theme.ACCENT);
			ui.textC("Noch keine Daten verfügbar", x + w / 2, cy + 4, Theme.FAINT);
			return;
		}
		for (int i = 0; i < Math.min(max, lines.size()); i++) {
			Line l = lines.get(i);
			boolean hv = ui.hover(x + 4, ry - 2, w - 8, 12);
			if (hv) ui.rrect(x + 4, ry - 2, w - 8, 12, 3, Theme.SURFACE3);
			ui.text((i + 1) + "", x + 8, ry, Theme.FAINT);
			ui.text(ui.fit(l.left(), w - 24 - ui.tw(l.right()) - 14), x + 24, ry, Theme.TEXT);
			ui.textR(l.right(), x + w - 8, ry, l.color());
			final String it = l.item();
			ui.hit(x + 4, ry - 2, w - 8, 12, () -> {
				if (it != null) scr.openItem(L1ghtsScreen.TAB_INVESTMENTS, it);
				else scr.selectTab(openTab);
			});
			ry += 12;
		}
	}
}
