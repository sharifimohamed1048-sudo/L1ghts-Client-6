package com.l1ghts.client.model;

/** Referenzpreise ausserhalb des Auction House (Preise pro Einzelstueck). */
public enum RefKind {
	/** Fester Sell-Preis des Servers (Ertrag beim Verkauf an das System). */
	NPC_SELL,
	/** Hoechster offener Kaufauftrag (Ertrag, wenn man einen Auftrag beliefert). */
	ORDER_PAYOUT
}
