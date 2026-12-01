package com.l1ghts.client.model;

/**
 * Ein aus einem Minecraft-GUI-Slot gelesenes Angebot (Roh-Daten, noch ohne Bewertung).
 * remainingMinutes ist NaN, wenn die Restlaufzeit nicht ermittelbar war.
 */
public record RawListing(String itemId, String displayName, int count, double totalPrice,
						 String seller, double remainingMinutes, boolean special) {
	public double unitPrice() {
		return count > 0 ? totalPrice / count : Double.NaN;
	}
}
