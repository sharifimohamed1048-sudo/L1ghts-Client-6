package com.l1ghts.client.analysis;

import com.l1ghts.client.config.L1ghtsConfig;

/** Gebuehren und Preisannahmen. Alle Raten als Anteil (0.05 = 5 %). */
public record Fees(double ahSaleTax, double ahListingFee, double orderTax, double npcTax, double undercut, double orderBidPremium, boolean confirmed) {

	public static Fees from(L1ghtsConfig c) {
		return new Fees(c.ahSaleTaxPct / 100, c.ahListingFeePct / 100, c.orderTaxPct / 100, c.npcTaxPct / 100,
			c.undercutPct / 100, c.orderBidPremiumPct / 100, c.feesConfirmed);
	}

	/** Netto-Erloes pro Stueck beim Einstellen im Auction House zum Preis p (nach Unterbietung, Steuer, Listing-Gebuehr). */
	public double ahNet(double p) {
		return p * (1 - undercut) * (1 - ahSaleTax - ahListingFee);
	}

	public double npcNet(double p) {
		return p * (1 - npcTax);
	}

	public double orderNet(double p) {
		return p * (1 - orderTax);
	}

	/** Kosten pro Stueck, wenn man einen eigenen Kaufauftrag knapp ueber dem besten offenen Auftrag platziert. */
	public double orderBidCost(double bestOpen) {
		return bestOpen * (1 + orderBidPremium);
	}
}
