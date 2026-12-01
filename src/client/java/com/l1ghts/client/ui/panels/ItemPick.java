package com.l1ghts.client.ui.panels;

import com.l1ghts.client.MarketService;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;
import com.l1ghts.client.util.ItemNames;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Item-Auswahl per Textfilter: liefert Treffer aus dem aktuellen Markt und zeichnet sie als Chips. */
final class ItemPick {
	private ItemPick() {}

	static List<String> matches(MarketService svc, String filter, int limit) {
		String f = filter.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		List<ItemMarket> l = new ArrayList<>();
		for (ItemMarket m : svc.snapshot().all()) {
			String id = m.item().toLowerCase(Locale.ROOT);
			if (f.isEmpty() || id.contains(f) || ItemNames.pretty(m.item()).toLowerCase(Locale.ROOT).replace(' ', '_').contains(f)) l.add(m);
		}
		l.sort(Comparator.comparingLong(ItemMarket::units).reversed());
		List<String> out = new ArrayList<>();
		for (ItemMarket m : l) {
			out.add(m.item());
			if (out.size() >= limit) break;
		}
		return out;
	}

	/** Zeichnet Chips in Zeilen; gibt die benoetigte Hoehe zurueck. */
	static int chips(Ui ui, int x, int y, int w, List<String> ids, String selected, Consumer<String> pick) {
		int cx = x, cy = y;
		for (String id : ids) {
			String label = ItemNames.pretty(id);
			int cw = ui.tw(label) + 14;
			if (cx + cw > x + w) {
				cx = x;
				cy += 20;
			}
			ui.button(cx, cy, cw, 16, label, id.equals(selected), () -> pick.accept(id));
			cx += cw + 5;
		}
		return cy + 20 - y;
	}

	static void ratingBar(Ui ui, int x, int y, int w, double impact, int max) {
		ui.rrect(x, y, w, 5, Theme.SURFACE3);
		int mid = x + w / 2;
		int len = (int) Math.round(Math.abs(impact) / max * (w / 2.0));
		if (impact >= 0) ui.rrect(mid, y, Math.max(2, len), 5, Theme.GREEN);
		else ui.rrect(mid - Math.max(2, len), y, Math.max(2, len), 5, Theme.RED);
		ui.rect(mid, y - 1, 1, 7, Theme.FAINT);
	}
}
