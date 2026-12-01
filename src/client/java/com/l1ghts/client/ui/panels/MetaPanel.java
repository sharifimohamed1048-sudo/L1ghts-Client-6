package com.l1ghts.client.ui.panels;

import com.l1ghts.client.analysis.BudgetPlanner;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.TableView;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.Money;

import java.util.ArrayList;
import java.util.List;

/** Meta Finder: automatische Suche, Ranking, Budget- und Filtersystem. */
public final class MetaPanel extends Panel {
	private static final double[] BUDGETS = {1e6, 1e7, 4e7, 7e7, 1e8};
	private static final String[] BUDGET_LABELS = {"1M", "10M", "40M", "70M", "100M"};
	private static final double[] MIN_PROFIT = {0, 1e5, 1e6, 5e6};
	private static final double[] MIN_ROI = {0, 5, 10, 25};
	private static final double[] MIN_LIQ = {0, 40, 75};

	private final TableView<Opportunity> table = new TableView<>(List.of(
		new TableView.Col("Meta", 3.6, false), new TableView.Col("Investment", 1.1, true), new TableView.Col("Revenue", 1.1, true),
		new TableView.Col("Profit", 1.1, true), new TableView.Col("ROI", 0.8, true), new TableView.Col("Liquidity", 0.9, true),
		new TableView.Col("Risk", 0.7, true), new TableView.Col("Time", 0.8, true)));
	private volatile List<Opportunity> all = List.of();
	private volatile BudgetPlanner.Plan plan;
	private volatile boolean loading;
	private double budget;
	private int fProfit, fRoi, fLiq, fType;
	private boolean showPlan;
	private Opportunity sel;

	public MetaPanel(L1ghtsScreen scr) {
		super(scr);
		budget = svc.cfg.budget;
		table.setSort(3, true);
		table.onClick = o -> sel = o;
	}

	@Override
	public String name() {
		return "Meta Finder";
	}

	@Override
	public void onShow() {
		budget = svc.cfg.budget;
		reload();
	}

	@Override
	public void onEnter() {
		var v = Money.parse(scr.inputText().trim());
		if (v != null && v.signum() > 0) {
			setBudget(v.doubleValue());
			scr.setInput("");
		}
	}

	private void setBudget(double b) {
		budget = b;
		svc.cfg.budget = b;
		svc.saveConfig();
		reload();
	}

	private void reload() {
		if (loading) return;
		loading = true;
		final double b = budget;
		svc.async(() -> {
			try {
				all = svc.findFor(b);
				plan = svc.plan(b);
				apply();
			} finally {
				loading = false;
			}
		});
	}

	private void apply() {
		List<TableView.Row<Opportunity>> rows = new ArrayList<>();
		for (Opportunity o : all) {
			if (o.quantity() <= 0) continue;
			if (o.profit() < MIN_PROFIT[fProfit] || o.roiPct() < MIN_ROI[fRoi]) continue;
			if (MIN_LIQ[fLiq] > 0 && (Double.isNaN(o.liquidity()) || o.liquidity() < MIN_LIQ[fLiq])) continue;
			if (fType == 1 && o.type() != Opportunity.Type.CRAFT) continue;
			if (fType == 2 && o.type() != Opportunity.Type.FLIP) continue;
			rows.add(new TableView.Row<>(new String[]{o.name(), OppFormat.money(o.investment()), OppFormat.money(o.revenue()), OppFormat.money(o.profit()),
				String.format(java.util.Locale.ROOT, "%.1f%%", o.roiPct()), OppFormat.liq(o), o.riskLabel(), OppFormat.time(o)},
				new int[]{0, 0, 0, Theme.GREEN, Theme.GREEN, OppFormat.liqColor(o), OppFormat.riskColor(o), 0},
				new double[]{0, o.investment(), o.revenue(), o.profit(), o.roiPct(), Double.isNaN(o.liquidity()) ? -1 : o.liquidity(), 100 - o.risk(), Double.isNaN(o.daysToSell()) ? 9999 : -o.daysToSell()}, o));
		}
		table.setRows(rows);
	}

	@Override
	public boolean scroll(double mx, double my, double dy) {
		return table.scroll(dy);
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		ui.title("Meta Finder – automatische Suche nach Money-Making-Methoden", x, y, Theme.TEXT);
		ui.text(loading ? "berechne..." : all.size() + " Kandidaten", x + w - 90, y, Theme.FAINT);

		// Budget-Zeile
		int by = y + 14;
		ui.text("Budget", x, by + 4, Theme.MUTED);
		int bx = x + 44;
		for (int i = 0; i < BUDGETS.length; i++) {
			final double b = BUDGETS[i];
			ui.button(bx, by, 40, 16, BUDGET_LABELS[i], Math.abs(budget - b) < 1, () -> setBudget(b));
			bx += 44;
		}
		scr.input(bx + 4, by - 1, 120, 18, "eigenes Budget + Enter");
		ui.text("aktuell " + Money.format(budget), bx + 132, by + 4, Theme.ACCENT_HI);

		// Filter-Zeile
		int fy = by + 22;
		int fx = x;
		String[] types = {"Alle", "Crafting", "Flipping"};
		fx += chip(ui, fx, fy, "Profit >= " + Money.format(MIN_PROFIT[fProfit]), fProfit > 0, () -> { fProfit = (fProfit + 1) % MIN_PROFIT.length; apply(); });
		fx += chip(ui, fx, fy, "ROI >= " + (int) MIN_ROI[fRoi] + "%", fRoi > 0, () -> { fRoi = (fRoi + 1) % MIN_ROI.length; apply(); });
		fx += chip(ui, fx, fy, "Liquiditaet >= " + (int) MIN_LIQ[fLiq], fLiq > 0, () -> { fLiq = (fLiq + 1) % MIN_LIQ.length; apply(); });
		fx += chip(ui, fx, fy, "Typ: " + types[fType], fType > 0, () -> { fType = (fType + 1) % 3; apply(); });
		chip(ui, x + w - 110, fy, showPlan ? "Tabelle anzeigen" : "Budgetplan", showPlan, () -> showPlan = !showPlan);

		int top = fy + 22, detailH = 92;
		if (showPlan) {
			planView(ui, x, top, w, h - (top - y));
			return;
		}
		table.render(ui, x, top, w, h - (top - y) - detailH - 6);
		detail(ui, x, y + h - detailH, w, detailH);
	}

	private int chip(Ui ui, int x, int y, String label, boolean active, Runnable r) {
		int cw = ui.tw(label) + 14;
		ui.button(x, y, cw, 16, label, active, r);
		return cw + 6;
	}

	private void detail(Ui ui, int x, int y, int w, int h) {
		ui.card(x, y, w, h);
		if (sel == null) {
			ui.text("Meta waehlen: Schritte, Kosten, Risiken. Gewinne sind nach Gebuehren und durch Angebot/Nachfrage begrenzt.", x + 8, y + 8, Theme.FAINT);
			return;
		}
		Opportunity o = sel;
		ui.text(ui.fit(o.name(), w - 16), x + 8, y + 6, Theme.ACCENT_HI);
		ui.text("Kosten (Einkauf aller Materialien) " + Money.exact(java.math.BigDecimal.valueOf(o.investment())) + "  |  " + o.capacityNote(), x + 8, y + 18, Theme.MUTED);
		int ly = y + 30;
		for (String s : o.steps()) {
			if (ly > y + h - 12) break;
			ui.text(ui.fit("- " + s, w - 16), x + 8, ly, Theme.TEXT);
			ly += 10;
		}
		for (String s : o.warnings()) {
			if (ly > y + h - 10) break;
			ui.text(ui.fit("! " + s, w - 16), x + 8, ly, Theme.AMBER);
			ly += 10;
		}
	}

	private void planView(Ui ui, int x, int y, int w, int h) {
		BudgetPlanner.Plan p = plan;
		ui.card(x, y, w, h);
		if (p == null) {
			ui.text("Noch kein Plan berechnet.", x + 8, y + 8, Theme.FAINT);
			return;
		}
		ui.text("Budgetplan fuer " + Money.format(p.budget()), x + 8, y + 7, Theme.ACCENT_HI);
		ui.text("Investiert " + Money.format(p.invested()) + "  |  Reserve (nicht investiert) " + Money.format(p.reserve()) + "  |  erwarteter Gewinn " + Money.format(p.expectedProfit()) + "  (ROI " + String.format(java.util.Locale.ROOT, "%.1f%%", p.expectedRoiPct()) + ")", x + 8, y + 20, Theme.TEXT);
		ui.bar(x + 8, y + 34, w - 16, 6, p.budget() > 0 ? p.invested() / p.budget() : 0, Theme.ACCENT);
		int ly = y + 48;
		for (var a : p.allocations()) {
			if (ly > y + h - 12) break;
			ui.text(ui.fit(a.opp().name(), w / 2), x + 8, ly, Theme.TEXT);
			ui.textR(a.quantity() + " Stk   Einsatz " + Money.format(a.invest()) + "   Gewinn +" + Money.format(a.profit()), x + w - 10, ly, Theme.GREEN);
			ly += 12;
		}
		if (p.allocations().isEmpty()) ui.text("Keine ausreichend liquide Meta fuer dieses Budget gefunden.", x + 8, ly, Theme.AMBER);
		ui.text("Hinweis: Metas mit gleichen Materialien sind nicht gegeneinander abgeglichen.", x + 8, y + h - 12, Theme.FAINT);
	}
}
