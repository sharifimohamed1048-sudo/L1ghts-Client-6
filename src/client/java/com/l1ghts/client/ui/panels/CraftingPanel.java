package com.l1ghts.client.ui.panels;

import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.TableView;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.ItemNames;
import com.l1ghts.client.util.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Automatischer Crafting Meta Finder mit Materialkosten, Profitabilitaet und Produktionssimulation. */
public final class CraftingPanel extends Panel {
	private final TableView<Opportunity> table = new TableView<>(List.of(
		new TableView.Col("Crafting-Meta", 3.4, false), new TableView.Col("Kosten/Stk", 1.0, true), new TableView.Col("Netto/Stk", 1.0, true),
		new TableView.Col("Gewinn/Stack", 1.1, true), new TableView.Col("ROI", 0.8, true), new TableView.Col("Menge", 0.8, true),
		new TableView.Col("Liq.", 0.6, true), new TableView.Col("Risiko", 0.7, true)));
	private volatile List<Opportunity> opps = List.of();
	private volatile boolean loading;
	private boolean showPaper = false;
	private long loadedFor = -1;
	private Opportunity sel;
	private long simQty = -1;

	public CraftingPanel(L1ghtsScreen scr) {
		super(scr);
		table.setSort(3, true);
		table.onClick = o -> {
			sel = o;
			simQty = -1;
		};
	}

	@Override
	public String name() {
		return "Crafting";
	}

	@Override
	public void onShow() {
		load();
	}

	private void load() {
		if (loading) return;
		loading = true;
		final double budget = svc.cfg.budget;
		svc.async(() -> {
			try {
				List<Opportunity> l = new ArrayList<>();
				for (Opportunity o : svc.findFor(budget)) if (o.type() == Opportunity.Type.CRAFT) l.add(o);
				opps = l;
				loadedFor = svc.snapshot().ts;
				rebuild();
			} finally {
				loading = false;
			}
		});
	}

	private void rebuild() {
		List<TableView.Row<Opportunity>> rows = new ArrayList<>();
		for (Opportunity o : opps) {
			if (!showPaper && o.quantity() <= 0) continue;
			double stack = 64 * (o.unitNet() - o.unitCost());
			rows.add(new TableView.Row<>(new String[]{o.name(), OppFormat.money(o.unitCost()), OppFormat.money(o.unitNet()), OppFormat.money(stack),
				String.format(java.util.Locale.ROOT, "%.1f%%", o.roiPct()), String.valueOf(o.quantity()), OppFormat.liq(o), o.riskLabel()},
				new int[]{o.quantity() <= 0 ? Theme.FAINT : 0, 0, 0, Theme.GREEN, Theme.GREEN, 0, OppFormat.liqColor(o), OppFormat.riskColor(o)},
				new double[]{0, o.unitCost(), o.unitNet(), stack, o.roiPct(), o.quantity(), Double.isNaN(o.liquidity()) ? -1 : o.liquidity(), 100 - o.risk()}, o));
		}
		table.setRows(rows);
	}

	@Override
	public boolean scroll(double mx, double my, double dy) {
		return table.scroll(dy);
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		if (loadedFor != svc.snapshot().ts && !loading) load();
		ui.title("Crafting Meta Finder", x, y, Theme.TEXT);
		ui.text(loading ? "berechne..." : opps.size() + " Rezept-Ketten geprueft  |  Budget " + Money.format(svc.cfg.budget), x + 130, y, Theme.FAINT);
		ui.button(x + w - 190, y - 5, 190, 16, showPaper ? "Papier-Profite: AN" : "Papier-Profite: AUS", showPaper, () -> {
			showPaper = !showPaper;
			rebuild();
		});
		int detailH = 112;
		table.render(ui, x, y + 16, w, h - 16 - detailH - 6);
		detail(ui, x, y + h - detailH, w, detailH);
	}

	private void detail(Ui ui, int x, int y, int w, int h) {
		ui.card(x, y, w, h);
		if (sel == null) {
			ui.text("Zeile waehlen: Materialkosten, Schritte und Produktionssimulation.", x + 8, y + 8, Theme.FAINT);
			return;
		}
		Opportunity o = sel;
		long qty = simQty < 0 ? o.quantity() : simQty;
		ui.text(ui.fit(o.name(), w - 16), x + 8, y + 7, Theme.ACCENT_HI);
		int sx = x + 8;
		String[] labels = {"64", "640", "6400", "Max"};
		long[] vals = {64, 640, 6400, -1};
		ui.text("Simulation:", sx, y + 22, Theme.MUTED);
		int bx = sx + 62;
		for (int i = 0; i < labels.length; i++) {
			final long v = vals[i];
			boolean act = v < 0 ? simQty < 0 : simQty == v;
			ui.button(bx, y + 18, 40, 14, labels[i], act, () -> simQty = v);
			bx += 44;
		}
		BigDecimal q = BigDecimal.valueOf(qty);
		BigDecimal cost = BigDecimal.valueOf(o.unitCost()).multiply(q), rev = BigDecimal.valueOf(o.unitNet()).multiply(q), prof = rev.subtract(cost);
		ui.text("Menge " + qty + "  Kosten " + Money.exact(cost) + "  Erloes " + Money.exact(rev) + "  Gewinn", bx + 6, y + 22, Theme.TEXT);
		ui.text(Money.exact(prof), bx + 6 + ui.tw("Menge " + qty + "  Kosten " + Money.exact(cost) + "  Erloes " + Money.exact(rev) + "  Gewinn "), y + 22, Theme.signColor(prof.doubleValue()));
		int ly = y + 38;
		if (qty > o.marketCap()) {
			ui.text("Achtung: Menge ueber dem realistisch verfuegbaren Maximum (" + o.marketCap() + ") – Preise geben nach.", x + 8, ly, Theme.AMBER);
			ly += 11;
		}
		for (String s : o.steps()) {
			if (ly > y + h - 14) break;
			ui.text(ui.fit("- " + s, w - 16), x + 8, ly, Theme.MUTED);
			ly += 11;
		}
		for (String s : o.warnings()) {
			if (ly > y + h - 12) break;
			ui.text(ui.fit("! " + s, w - 16), x + 8, ly, Theme.AMBER);
			ly += 11;
		}
	}
}
