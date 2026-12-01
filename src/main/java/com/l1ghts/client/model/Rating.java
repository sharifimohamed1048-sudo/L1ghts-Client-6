package com.l1ghts.client.model;

public enum Rating {
	STRONG_BUY("STRONG BUY"), BUY("BUY"), HOLD("HOLD"), SELL("SELL"), AVOID("AVOID"),
	INSUFFICIENT_DATA("KEINE AUSREICHENDEN DATEN");

	public final String label;

	Rating(String label) {
		this.label = label;
	}
}
