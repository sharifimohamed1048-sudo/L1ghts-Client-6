package com.l1ghts.client.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Sortierbare, scrollbare Tabelle (immediate mode). Klick auf Kopfzeile sortiert, Klick auf Zeile waehlt. */
public final class TableView<T> {
	public record Col(String title, double weight, boolean right) {}

	public record Row<T>(String[] cells, int[] colors, double[] keys, T payload) {}

	private final List<Col> cols;
	private List<Row<T>> rows = new ArrayList<>();
	private List<Row<T>> sorted = new ArrayList<>();
	private int sortCol = -1;
	private boolean desc = true;
	private int scroll = 0;
	public Consumer<T> onClick;
	public T selected;
	private static final int ROW_H = 14;
	private int visibleRows = 10;

	public TableView(List<Col> cols) {
		this.cols = cols;
	}

	public void setSort(int col, boolean desc) {
		this.sortCol = col;
		this.desc = desc;
		resort();
	}

	public void setRows(List<Row<T>> rows) {
		this.rows = rows;
		resort();
	}

	public int size() {
		return rows.size();
	}

	private void resort() {
		sorted = new ArrayList<>(rows);
		if (sortCol >= 0) {
			Comparator<Row<T>> c = Comparator.comparingDouble(r -> r.keys() == null || sortCol >= r.keys().length || Double.isNaN(r.keys()[sortCol]) ? -Double.MAX_VALUE : r.keys()[sortCol]);
			sorted.sort(desc ? c.reversed() : c);
		}
		scroll = Math.min(scroll, Math.max(0, sorted.size() - visibleRows));
	}

	public boolean scroll(double dy) {
		int max = Math.max(0, sorted.size() - visibleRows);
		int ns = (int) Math.max(0, Math.min(max, scroll - Math.signum(dy) * 3));
		boolean ch = ns != scroll;
		scroll = ns;
		return true;
	}

	public void render(Ui ui, int x, int y, int w, int h) {
		double total = 0;
		for (Col c : cols) total += c.weight();
		visibleRows = Math.max(1, (h - ROW_H - 2) / ROW_H);
		ui.rrect(x, y, w, h, Theme.SURFACE);
		ui.rect(x, y, w, ROW_H + 2, Theme.SURFACE2);
		int cx = x + 6;
		int[] xs = new int[cols.size()], ws = new int[cols.size()];
		for (int i = 0; i < cols.size(); i++) {
			int cw = (int) Math.round((w - 12) * cols.get(i).weight() / total);
			xs[i] = cx;
			ws[i] = cw;
			cx += cw;
			final int col = i;
			String t = cols.get(i).title() + (sortCol == i ? (desc ? " v" : " ^") : "");
			int color = sortCol == i ? Theme.ACCENT_HI : Theme.MUTED;
			if (cols.get(i).right()) ui.textR(ui.fit(t, ws[i] - 4), xs[i] + ws[i] - 4, y + 4, color);
			else ui.text(ui.fit(t, ws[i] - 4), xs[i], y + 4, color);
			ui.hit(xs[i], y, ws[i], ROW_H + 2, () -> {
				if (sortCol == col) desc = !desc;
				else {
					sortCol = col;
					desc = true;
				}
				resort();
			});
		}
		int ry = y + ROW_H + 2;
		for (int r = 0; r < visibleRows && scroll + r < sorted.size(); r++) {
			Row<T> row = sorted.get(scroll + r);
			boolean hv = ui.hover(x, ry, w, ROW_H);
			boolean sel = row.payload() != null && row.payload().equals(selected);
			if (sel) ui.rect(x + 1, ry, w - 2, ROW_H, Theme.ACCENT_DIM);
			else if (hv) ui.rect(x + 1, ry, w - 2, ROW_H, Theme.SURFACE3);
			else if (r % 2 == 1) ui.rect(x + 1, ry, w - 2, ROW_H, 0x10FFFFFF);
			for (int i = 0; i < cols.size(); i++) {
				String s = row.cells()[i] == null ? "" : row.cells()[i];
				int color = row.colors() != null && row.colors()[i] != 0 ? row.colors()[i] : Theme.TEXT;
				if (cols.get(i).right()) ui.textR(ui.fit(s, ws[i] - 4), xs[i] + ws[i] - 4, ry + 3, color);
				else ui.text(ui.fit(s, ws[i] - 4), xs[i], ry + 3, color);
			}
			final Row<T> fr = row;
			ui.hit(x, ry, w, ROW_H, () -> {
				selected = fr.payload();
				if (onClick != null && fr.payload() != null) onClick.accept(fr.payload());
			});
			ry += ROW_H;
		}
		if (sorted.size() > visibleRows) {
			int trackH = h - ROW_H - 6;
			int thumbH = Math.max(12, trackH * visibleRows / sorted.size());
			int thumbY = y + ROW_H + 4 + (trackH - thumbH) * scroll / Math.max(1, sorted.size() - visibleRows);
			ui.rrect(x + w - 4, thumbY, 3, thumbH, Theme.FAINT);
		}
		if (sorted.isEmpty()) ui.textC("Keine Eintraege", x + w / 2, y + h / 2, Theme.FAINT);
	}
}
