package com.l1ghts.client.model;

/** Aus welcher Spieloberflaeche stammt ein Scan. */
public enum ScanKind {
	/** Auction House: Angebote anderer Spieler (Preis gilt fuer den ganzen Stack). */
	AUCTION,
	/** Order-System: offene Kaufauftraege (Auszahlung beim Beliefern). */
	ORDER,
	/** Normaler Sell-Shop: Systempreis. */
	SELL
}
