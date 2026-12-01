package com.l1ghts.client.ui;

/** Farbpalette: nahezu schwarzer Anthrazit, dunkles Grau, Lila als Akzent (ARGB). */
public final class Theme {
	private Theme() {}

	public static final int OVERLAY = 0xD00B0716;
	public static final int WINDOW = 0xFF0E0D15;
	public static final int WINDOW_TOP = 0xFF16122A;
	public static final int TITLEBAR = 0xFF1E1836;
	public static final int SIDEBAR = 0xFF11111A;
	public static final int SURFACE = 0xFF1B1730;
	public static final int SURFACE2 = 0xFF221C3A;
	public static final int SURFACE3 = 0xFF2D2450;
	public static final int BORDER = 0xFF342760;
	public static final int WIN_BORDER = 0xFF4A2A7E;
	public static final int ACCENT = 0xFF7C3AED;
	public static final int ACCENT_HI = 0xFFA05AFC;
	public static final int ACCENT_DIM = 0xFF3A2470;
	public static final int NAV_LEFT = 0xFF5F39B8;
	public static final int NAV_RIGHT = 0xFF4A1A9A;
	public static final int TEXT = 0xFFF4F0FF;
	public static final int MUTED = 0xFFB4AECB;
	public static final int FAINT = 0xFF7A7396;
	public static final int GREEN = 0xFF34D399;
	public static final int RED = 0xFFF87171;
	public static final int AMBER = 0xFFFBBF24;
	public static final int WARN_BG = 0xFF2F2421;
	public static final int WARN_BORDER = 0xFF4D382C;
	public static final int ONLINE = 0xFF21D662;
	public static final int CALC_BG = 0xFF231542;
	public static final int CALC_DISPLAY = 0xFF100F1A;
	public static final int CALC_KEY = 0xFF1A1730;
	public static final int CALC_FUNC = 0xFF322154;
	public static final int CALC_OP = 0xFF2E2150;
	public static final int DOT_RED = 0xFFFD5061;
	public static final int DOT_YELLOW = 0xFFFBBB3D;
	public static final int DOT_GREEN = 0xFF1BD042;

	public static int lerp(int a, int b, double t) {
		int r = 0;
		for (int s = 24; s >= 0; s -= 8) {
			int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
			r |= ((int) Math.round(ca + (cb - ca) * t) & 0xFF) << s;
		}
		return r;
	}

	public static int withAlpha(int argb, int alpha) {
		return (alpha << 24) | (argb & 0x00FFFFFF);
	}

	public static int ratingColor(String label) {
		return switch (label) {
			case "STRONG BUY" -> GREEN;
			case "BUY" -> 0xFF86EFAC;
			case "HOLD" -> AMBER;
			case "SELL" -> 0xFFFB923C;
			case "AVOID" -> RED;
			default -> MUTED;
		};
	}

	public static int signColor(double v) {
		return Double.isNaN(v) ? MUTED : v > 0 ? GREEN : v < 0 ? RED : TEXT;
	}
}
