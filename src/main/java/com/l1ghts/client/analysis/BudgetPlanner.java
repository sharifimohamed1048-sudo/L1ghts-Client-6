package com.l1ghts.client.analysis;

import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.Opportunity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Verteilt ein Budget auf Metas. Es wird nicht zwingend alles investiert: Reserve bleibt liegen, und
 * Metas unter dem Mindest-ROI sowie Metas ohne beobachtete Nachfrage werden nicht beruecksichtigt.
 * Hinweis: Mehrere Metas, die dieselben Materialien benoetigen, werden nicht gegeneinander abgeglichen.
 */
public final class BudgetPlanner {
	private BudgetPlanner() {}

	public record Allocation(Opportunity opp, long quantity, double invest, double profit) {}

	public record Plan(List<Allocation> allocations, double budget, double invested, double reserve, double expectedProfit, double expectedRoiPct) {}

	public static Plan plan(List<Opportunity> opps, double budget, L1ghtsConfig cfg) {
		double reserve = budget * cfg.reservePct / 100.0;
		double remaining = budget - reserve;
		List<Opportunity> cand = new ArrayList<>();
		for (Opportunity o : opps) {
			if (o.marketCap() > 0 && o.unitNet() > o.unitCost() && o.roiPct() >= cfg.minRoiPct) cand.add(o);
		}
		// Rang: Gewinn pro eingesetztem Kapital, gewichtet mit Liquiditaet und Risiko
		cand.sort(Comparator.comparingDouble((Opportunity o) -> o.roiPct() * (0.3 + 0.7 * (Double.isNaN(o.liquidity()) ? 25 : o.liquidity()) / 100.0) * (1 - 0.5 * o.risk() / 100.0)).reversed());
		List<Allocation> out = new ArrayList<>();
		double invested = 0, profit = 0;
		for (Opportunity o : cand) {
			if (remaining < o.unitCost()) continue;
			long q = Math.min(o.marketCap(), (long) Math.floor(remaining / o.unitCost()));
			if (q <= 0) continue;
			double inv = q * o.unitCost(), pr = q * (o.unitNet() - o.unitCost());
			out.add(new Allocation(o, q, inv, pr));
			remaining -= inv;
			invested += inv;
			profit += pr;
		}
		double roi = invested > 0 ? profit / invested * 100 : 0;
		return new Plan(out, budget, invested, budget - invested, profit, roi);
	}
}
