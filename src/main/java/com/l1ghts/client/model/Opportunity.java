package com.l1ghts.client.model;

import java.util.List;

/**
 * Eine gefundene Money-Making-Meta. Alle Geldwerte sind Gesamtwerte fuer {@code quantity} Endprodukte.
 * Liquiditaet 0..100, Risiko 0..100 (hoeher = riskanter).
 */
public record Opportunity(String name, Type type, String product, long quantity,
						  double investment, double revenue, double profit, double roiPct,
						  double unitCost, double unitNet, double liquidity, double risk,
						  double daysToSell, String capacityNote, List<String> steps,
						  List<String> warnings, double score, long marketCap) {

	public enum Type { FLIP, CRAFT }

	public String riskLabel() {
		return risk < 30 ? "LOW" : risk < 60 ? "MEDIUM" : "HIGH";
	}
}
