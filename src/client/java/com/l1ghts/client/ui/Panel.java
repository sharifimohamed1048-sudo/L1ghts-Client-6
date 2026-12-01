package com.l1ghts.client.ui;

import com.l1ghts.client.L1ghts;
import com.l1ghts.client.MarketService;

/** Ein Reiter der Oberflaeche. Zeichnet sich in dem ihm zugewiesenen Rechteck. */
public abstract class Panel {
	protected final L1ghtsScreen scr;
	protected final MarketService svc = L1ghts.service;

	protected Panel(L1ghtsScreen scr) {
		this.scr = scr;
	}

	public abstract String name();

	/** Wird beim Wechseln auf den Reiter aufgerufen. */
	public void onShow() {}

	/** Refresh-Knopf: Daten dieses Reiters neu berechnen. */
	public void refreshView() {
		onShow();
	}

	public abstract void render(Ui ui, int x, int y, int w, int h);

	public boolean scroll(double mx, double my, double dy) {
		return false;
	}

	/** Text im gemeinsamen Eingabefeld hat sich geaendert. */
	public void onInput(String text) {}

	public void onEnter() {}

	/** Setzt ein Item (Deep-Link aus anderen Reitern). */
	public void selectItem(String itemId) {}

	protected static String ago(long ts) {
		if (ts <= 0) return "nie";
		long s = Math.max(0, (System.currentTimeMillis() - ts) / 1000);
		if (s < 90) return "vor " + s + " s";
		if (s < 5400) return "vor " + (s / 60) + " min";
		if (s < 172800) return "vor " + (s / 3600) + " h";
		return "vor " + (s / 86400) + " Tagen";
	}
}
