package com.l1ghts.client.analysis;

import com.l1ghts.client.model.ItemMarket;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Exakte Gewinnberechnung (BigDecimal) fuer Einzel-Items: Vergleich der Verkaufsarten. */
public final class ProfitCalc {
	private ProfitCalc() {}

	public enum Route {
		AH_LIST("Auction House (einstellen)"), NPC_SELL("Normaler Sell-Preis"), ORDER_FILL("Order beliefern");

		public final String label;

		Route(String label) {
			this.label = label;
		}
	}

	public record RouteEval(Route route, BigDecimal gross, BigDecimal net, BigDecimal profitUnit, BigDecimal profitStack,
							BigDecimal roiPct, BigDecimal capital) {}

	private static BigDecimal bd(double v) {
		return BigDecimal.valueOf(v);
	}

	/** Gewinn pro Einheit: Netto-Erloes minus Einkaufskosten. */
	public static BigDecimal profit(BigDecimal cost, BigDecimal net) {
		return net.subtract(cost);
	}

	public static BigDecimal roiPct(BigDecimal cost, BigDecimal profit) {
		if (cost.signum() == 0) return BigDecimal.ZERO;
		return profit.multiply(BigDecimal.valueOf(100)).divide(cost, 4, RoundingMode.HALF_UP);
	}

	/** Bewertet alle verfuegbaren Verkaufsarten fuer ein Item bei gegebenen Einkaufskosten pro Stueck. */
	public static List<RouteEval> evalRoutes(ItemMarket m, double unitCost, int stackSize, Fees f) {
		List<RouteEval> out = new ArrayList<>();
		BigDecimal cost = bd(unitCost);
		if (m.hasAh()) out.add(route(Route.AH_LIST, m.ahLow(), f.ahNet(m.ahLow()), cost, stackSize));
		if (m.hasNpc()) out.add(route(Route.NPC_SELL, m.npcSell(), f.npcNet(m.npcSell()), cost, stackSize));
		if (m.hasOrder()) out.add(route(Route.ORDER_FILL, m.orderPayout(), f.orderNet(m.orderPayout()), cost, stackSize));
		out.sort(Comparator.comparing(RouteEval::net).reversed());
		return out;
	}

	private static RouteEval route(Route r, double gross, double net, BigDecimal cost, int stack) {
		BigDecimal n = bd(net);
		BigDecimal p = profit(cost, n);
		return new RouteEval(r, bd(gross), n, p, p.multiply(BigDecimal.valueOf(stack)), roiPct(cost, p), cost.multiply(BigDecimal.valueOf(stack)));
	}

	/** Beste Verkaufsart (hoechster Netto-Erloes) fuer ein Item, das man schon besitzt. */
	public static RouteEval bestSell(ItemMarket m, Fees f) {
		List<RouteEval> l = evalRoutes(m, 0, 64, f);
		return l.isEmpty() ? null : l.get(0);
	}
}
