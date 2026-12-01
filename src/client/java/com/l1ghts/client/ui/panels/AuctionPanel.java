package com.l1ghts.client.ui.panels;

import com.l1ghts.client.analysis.Fees;
import com.l1ghts.client.analysis.Liquidity;
import com.l1ghts.client.analysis.ProfitCalc;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.TableView;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AuctionPanel extends Panel {
	private final TableView<String> table = new TableView<>(List.of(
		new TableView.Col("Item", 2.4, false), new TableView.Col("Guenstigster", 1.2, true), new TableView.Col("Median", 1.1, true),
		new TableView.Col("Schnitt", 1.1, true), new TableView.Col("Angeb.", 0.8, true), new TableView.Col("Menge", 0.9, true),
		new TableView.Col("Sell", 1.0, true), new TableView.Col("Order", 1.0, true), new TableView.Col("Verk./Tag", 1.0, true),
		new TableView.Col("Bester Verkauf", 2.3, false)));
	private String filter = "";
	private long builtAt = -1;
	private String builtFilter = null;

	public AuctionPanel(L1ghtsScreen scr) {
		super(scr);
		table.setSort(4, true);
		table.onClick = id -> scr.openItem(L1ghtsScreen.TAB_INVESTMENTS, id);
	}

	@Override
	public String name() {
		return "Auction House";
	}

	@Override
	public void onInput(String text) {
		filter = text.trim().toLowerCase(Locale.ROOT);
	}

	@Override
	public boolean scroll(double mx, double my, double dy) {
		return table.scroll(dy);
	}

	private void rebuild() {
		Fees f = Fees.from(svc.cfg);
		List<TableView.Row<String>> rows = new ArrayList<>();
		for (ItemMarket m : svc.snapshot().all()) {
			String name = ItemNames.pretty(m.item());
			if (!filter.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(filter) && !m.item().contains(filter)) continue;
			var best = ProfitCalc.bestSell(m, f);
			String bestTxt = best == null ? "-" : best.route().label.split(" ")[0] + " " + Money.format(best.net().doubleValue());
			double liq = Liquidity.scoreAh(m, 64);
			int liqColor = Double.isNaN(liq) ? Theme.FAINT : liq >= 75 ? Theme.GREEN : liq >= 40 ? Theme.AMBER : Theme.RED;
			rows.add(new TableView.Row<>(new String[]{
				name, m.hasAh() ? Money.format(m.ahLow()) : "-", m.hasAh() ? Money.format(m.ahMedian()) : "-", m.hasAh() ? Money.format(m.ahAvg()) : "-",
				String.valueOf(m.listings()), String.valueOf(m.units()), m.hasNpc() ? Money.format(m.npcSell()) : "-", m.hasOrder() ? Money.format(m.orderPayout()) : "-",
				m.hasSales() ? Money.format(m.soldPerDay()) : "?", bestTxt},
				new int[]{0, Theme.GREEN, 0, 0, 0, 0, 0, 0, liqColor, Theme.ACCENT_HI},
				new double[]{0, m.ahLow(), m.ahMedian(), m.ahAvg(), m.listings(), m.units(), m.npcSell(), m.orderPayout(), m.soldPerDay(), best == null ? Double.NaN : best.net().doubleValue()},
				m.item()));
		}
		table.setRows(rows);
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		if (builtAt != svc.snapshot().ts || !filter.equals(builtFilter)) {
			builtAt = svc.snapshot().ts;
			builtFilter = filter;
			rebuild();
		}
		ui.title("Auction House – Preise, Nachfrage, Verkaufsarten", x, y, Theme.TEXT);
		scr.input(x + w - 220, y - 5, 220, 18, "Filter (Item-Name) ...");
		int ty = y + 18;
		table.render(ui, x, ty, w, h - 18 - 16);
		ui.text(table.size() + " Items  |  Klick auf Zeile = Investment-Analyse  |  Kopfzeile = sortieren  |  ? = keine Verkaufsdaten", x, y + h - 10, Theme.FAINT);
	}
}
