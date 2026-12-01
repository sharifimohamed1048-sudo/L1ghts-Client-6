package com.l1ghts.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Duenne Zeichenschicht ueber GuiGraphicsExtractor (immediate mode). Nur hier werden Minecraft-Zeichenaufrufe
 * verwendet (fill, text, Font.width); die Panels rufen ausschliesslich diese Klasse auf.
 */
public final class Ui {
	public GuiGraphicsExtractor g;
	public Font font;
	public int mx, my;
	private final List<Hit> hits = new ArrayList<>();

	private record Hit(int x, int y, int w, int h, Runnable action) {}

	public void begin(GuiGraphicsExtractor g, Font font, int mx, int my) {
		this.g = g;
		this.font = font;
		this.mx = mx;
		this.my = my;
		hits.clear();
	}

	public int lh() {
		return font.lineHeight;
	}

	// ---------------------------------------------------------------- Formen

	public void rect(int x, int y, int w, int h, int color) {
		if (w <= 0 || h <= 0) return;
		g.fill(x, y, x + w, y + h, color);
	}

	/** Rechteck mit abgerundeten Ecken (Radius 3). */
	public void rrect(int x, int y, int w, int h, int color) {
		rrect(x, y, w, h, 3, color);
	}

	/** Rechteck mit frei waehlbarem Eckenradius (Treppen-Naeherung eines Viertelkreises). */
	public void rrect(int x, int y, int w, int h, int r, int color) {
		if (w <= 0 || h <= 0) return;
		r = Math.min(r, Math.min(w, h) / 2);
		if (r <= 0) {
			rect(x, y, w, h, color);
			return;
		}
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = r - (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
			rect(x + inset, y + i, w - 2 * inset, 1, color);
			rect(x + inset, y + h - 1 - i, w - 2 * inset, 1, color);
		}
		rect(x, y + r, w, h - 2 * r, color);
	}

	/** Senkrechter Farbverlauf in Baendern (ohne Rundung). */
	public void vgrad(int x, int y, int w, int h, int top, int bottom) {
		if (w <= 0 || h <= 0) return;
		int bands = Math.min(h, 48);
		for (int i = 0; i < bands; i++) {
			int y0 = y + h * i / bands, y1 = y + h * (i + 1) / bands;
			rect(x, y0, w, y1 - y0, Theme.lerp(top, bottom, bands == 1 ? 0 : i / (double) (bands - 1)));
		}
	}

	/** Waagerechter Farbverlauf in Baendern. */
	public void hgrad(int x, int y, int w, int h, int left, int right) {
		if (w <= 0 || h <= 0) return;
		int bands = Math.min(w, 32);
		for (int i = 0; i < bands; i++) {
			int x0 = x + w * i / bands, x1 = x + w * (i + 1) / bands;
			rect(x0, y, x1 - x0, h, Theme.lerp(left, right, bands == 1 ? 0 : i / (double) (bands - 1)));
		}
	}

	/** Gefuellter Kreis (Durchmesser d). */
	public void circle(int x, int y, int d, int color) {
		rrect(x, y, d, d, d / 2, color);
	}

	/** "Glas"-Karte: heller Rand, dunkle Flaeche, feine Lichtkante oben. */
	public void card(int x, int y, int w, int h) {
		rrect(x, y, w, h, 5, Theme.BORDER);
		rrect(x + 1, y + 1, w - 2, h - 2, 4, Theme.SURFACE);
		rect(x + 4, y + 1, w - 8, 1, 0x1CFFFFFF);
	}

	/** Voll abgerundete Pille mit Rand. */
	public void pill(int x, int y, int w, int h, int bg, int border) {
		rrect(x, y, w, h, h / 2, border);
		rrect(x + 1, y + 1, w - 2, h - 2, h / 2, bg);
	}

	/** Ueberschrift: leicht fett (doppelt gezeichnet). */
	public void title(String s, int x, int y, int color) {
		text(s, x, y, color);
		text(s, x + 1, y, color);
	}

	public void icon(Icons.Icon ic, int x, int y, int color) {
		ic.draw(this, x, y, color);
	}

	public void hline(int x, int y, int w, int color) {
		rect(x, y, w, 1, color);
	}

	public boolean hover(int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	// ---------------------------------------------------------------- Text

	public int tw(String s) {
		return font.width(s);
	}

	public void text(String s, int x, int y, int color) {
		g.text(font, s, x, y, color, false);
	}

	public void textR(String s, int xRight, int y, int color) {
		text(s, xRight - tw(s), y, color);
	}

	public void textC(String s, int xCenter, int y, int color) {
		text(s, xCenter - tw(s) / 2, y, color);
	}

	/** Kuerzt einen Text auf maxW Pixel (mit "..."). */
	public String fit(String s, int maxW) {
		if (tw(s) <= maxW) return s;
		String e = "...";
		int n = s.length();
		while (n > 0 && tw(s.substring(0, n) + e) > maxW) n--;
		return s.substring(0, n) + e;
	}

	public List<String> wrap(String s, int maxW) {
		List<String> out = new ArrayList<>();
		for (String para : s.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String cand = line.length() == 0 ? word : line + " " + word;
				if (tw(cand) <= maxW || line.length() == 0) {
					line = new StringBuilder(cand);
				} else {
					out.add(line.toString());
					line = new StringBuilder(word);
				}
			}
			out.add(line.toString());
		}
		return out;
	}

	// ---------------------------------------------------------------- Interaktion

	public void hit(int x, int y, int w, int h, Runnable action) {
		hits.add(new Hit(x, y, w, h, action));
	}

	/** Fuehrt die oberste Klickflaeche unter dem Mauszeiger aus. */
	public boolean click(double cx, double cy) {
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (cx >= h.x() && cx < h.x() + h.w() && cy >= h.y() && cy < h.y() + h.h()) {
				h.action().run();
				return true;
			}
		}
		return false;
	}

	public void button(int x, int y, int w, int h, String label, boolean active, Runnable action) {
		boolean hv = hover(x, y, w, h);
		if (active) {
			rrect(x, y, w, h, 4, Theme.ACCENT_HI);
			rrect(x + 1, y + 1, w - 2, h - 2, 4, Theme.ACCENT);
		} else {
			rrect(x, y, w, h, 4, hv ? Theme.ACCENT_DIM : Theme.BORDER);
			rrect(x + 1, y + 1, w - 2, h - 2, 4, hv ? Theme.SURFACE3 : Theme.SURFACE2);
		}
		textC(fit(label, w - 6), x + w / 2, y + (h - lh()) / 2 + 1, active ? 0xFFFFFFFF : hv ? Theme.TEXT : Theme.MUTED);
		hit(x, y, w, h, action);
	}

	public void badge(String s, int x, int y, int color) {
		int w = tw(s) + 10;
		rrect(x, y, w, lh() + 5, Theme.withAlpha(color, 0x38));
		text(s, x + 5, y + 3, color);
	}

	public int badgeWidth(String s) {
		return tw(s) + 10;
	}

	public void bar(int x, int y, int w, int h, double frac, int color) {
		rrect(x, y, w, h, Theme.SURFACE3);
		int fw = (int) Math.round(w * Math.max(0, Math.min(1, frac)));
		if (fw > 0) rrect(x, y, Math.max(fw, 4), h, color);
	}

	// ---------------------------------------------------------------- Diagramm

	/** Liniendiagramm mit Flaeche. v darf NaN enthalten (wird uebersprungen). */
	public void lineChart(int x, int y, int w, int h, double[] v, int color) {
		rrect(x, y, w, h, Theme.SURFACE2);
		if (v == null || v.length < 2) {
			textC("Keine Daten", x + w / 2, y + h / 2 - 4, Theme.FAINT);
			return;
		}
		double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
		for (double d : v) {
			if (Double.isNaN(d)) continue;
			lo = Math.min(lo, d);
			hi = Math.max(hi, d);
		}
		if (hi < lo) return;
		if (hi - lo < 1e-9) {
			hi += 1;
			lo -= 1;
		}
		int pad = 4, cw = w - 2 * pad, ch = h - 2 * pad;
		int prevY = -1;
		for (int px = 0; px < cw; px++) {
			double idx = px * (v.length - 1) / (double) Math.max(1, cw - 1);
			int i0 = (int) Math.floor(idx), i1 = Math.min(v.length - 1, i0 + 1);
			double a = v[i0], b = v[i1];
			if (Double.isNaN(a) || Double.isNaN(b)) continue;
			double val = a + (b - a) * (idx - i0);
			int py = y + pad + (int) Math.round((hi - val) / (hi - lo) * (ch - 1));
			int top = py, bottom = y + pad + ch;
			rect(x + pad + px, top, 1, bottom - top, Theme.withAlpha(color, 0x22));
			int from = prevY < 0 ? py : Math.min(prevY, py), to = prevY < 0 ? py : Math.max(prevY, py);
			rect(x + pad + px, from, 1, Math.max(1, to - from + 1), color);
			prevY = py;
		}
	}
}
