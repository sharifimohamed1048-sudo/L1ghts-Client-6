package com.l1ghts.client.model;

/**
 * Aktueller Marktzustand eines Items. Unbekannte Werte sind NaN – es wird nie geschaetzt oder erfunden.
 * Alle Preise gelten pro Einzelstueck.
 */
public record ItemMarket(String item, int listings, long units, double ahLow, double ahMedian, double ahAvg,
						 double npcSell, double orderPayout, double soldPerDay, double trackedDays,
						 long lastSeenTs, boolean salesReliable, long unitsNearLow) {

	public boolean hasAh() {
		return listings > 0 && !Double.isNaN(ahLow);
	}

	public boolean hasNpc() {
		return !Double.isNaN(npcSell);
	}

	public boolean hasOrder() {
		return !Double.isNaN(orderPayout);
	}

	public boolean hasSales() {
		return !Double.isNaN(soldPerDay);
	}
}
