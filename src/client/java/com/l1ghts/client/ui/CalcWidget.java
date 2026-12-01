package com.l1ghts.client.ui;

import com.l1ghts.client.calc.Calculator;

/** Rechner-Widget (Tastenfeld per Mausklick). Rechnet exakt ueber {@link Calculator}. */
public final class CalcWidget {
	public static final int WIDTH = 108;
	public static final int HEIGHT = 158;
	private static final int HEADER = 18;

	private static String expr = "";
	private static boolean evaluated = false;
	private static boolean error = false;
	public static boolean minimized = false;

	private CalcWidget() {}

	public static int height() {
		return minimized ? HEADER + 4 : HEIGHT;
	}

	private static boolean isOp(char c) {
		return c == '+' || c == '−' || c == '×' || c == '÷' || c == '-' || c == '*' || c == '/';
	}

	static void press(String k) {
		if (error) {
			expr = "";
			error = false;
			evaluated = false;
		}
		switch (k) {
			case "C" -> {
				expr = "";
				evaluated = false;
			}
			case "=" -> evaluate();
			case "±" -> {
				if (expr.isEmpty()) expr = "-";
				else if (expr.startsWith("-(") && expr.endsWith(")")) expr = expr.substring(2, expr.length() - 1);
				else if (expr.startsWith("-")) expr = expr.substring(1);
				else expr = "-(" + expr + ")";
			}
			case "%" -> {
				if (!expr.isEmpty() && Character.isDigit(expr.charAt(expr.length() - 1))) expr += "%";
				evaluated = false;
			}
			case "+", "−", "×", "÷" -> {
				if (expr.isEmpty()) {
					if (k.equals("−")) expr = "-";
					return;
				}
				evaluated = false;
				char last = expr.charAt(expr.length() - 1);
				if (isOp(last)) expr = expr.substring(0, expr.length() - 1);
				if (expr.isEmpty()) return;
				expr += k;
			}
			case "," -> {
				if (evaluated) {
					expr = "";
					evaluated = false;
				}
				int i = expr.length() - 1;
				while (i >= 0 && (Character.isDigit(expr.charAt(i)) || expr.charAt(i) == ',' || expr.charAt(i) == '.')) i--;
				String seg = expr.substring(i + 1);
				if (seg.contains(",") || seg.contains(".")) return;
				expr += seg.isEmpty() ? "0," : ",";
			}
			default -> {
				if (evaluated) {
					expr = "";
					evaluated = false;
				}
				if (expr.length() < 40) expr += k;
			}
		}
	}

	private static void evaluate() {
		if (expr.isEmpty() || evaluated) return;
		try {
			expr = Calculator.evalFormatted(expr);
			evaluated = true;
		} catch (RuntimeException e) {
			error = true;
			expr = "";
		}
	}

	private static String shown(Ui ui, int maxW) {
		if (error) return "Fehler";
		String s = expr.isEmpty() ? "0" : expr.replace('.', ',');
		if (ui.tw(s) <= maxW) return s;
		while (s.length() > 1 && ui.tw("…" + s) > maxW) s = s.substring(1);
		return "…" + s;
	}

	public static void render(Ui ui, int x, int y, Runnable onMinimize) {
		int w = WIDTH, h = height();
		ui.rrect(x, y, w, h, 6, Theme.BORDER);
		ui.rrect(x + 1, y + 1, w - 2, h - 2, 5, Theme.CALC_BG);
		ui.icon(Icons.CALC, x + 7, y + 4, Theme.ACCENT_HI);
		ui.title("Calculator", x + 22, y + 5, Theme.TEXT);
		int mx = x + w - 16;
		boolean hv = ui.hover(mx - 2, y + 2, 14, 14);
		ui.rect(mx + 1, y + 9, 8, 1, hv ? Theme.TEXT : Theme.MUTED);
		ui.hit(mx - 2, y + 2, 14, 14, onMinimize);
		if (minimized) return;

		int pad = 8;
		int dy = y + HEADER + 2;
		ui.rrect(x + pad, dy, w - 2 * pad, 22, 4, Theme.CALC_DISPLAY);
		ui.textR(shown(ui, w - 2 * pad - 10), x + w - pad - 5, dy + 7, Theme.TEXT);

		String[][] keys = {
			{"C", "±", "%", "÷"}, {"7", "8", "9", "×"}, {"4", "5", "6", "−"}, {"1", "2", "3", "+"}, {"0", "0", ",", "="}};
		int gap = 4, kh = 16, kw = (w - 2 * pad - 3 * gap) / 4;
		int ky = dy + 22 + 6;
		for (int r = 0; r < keys.length; r++) {
			for (int c = 0; c < 4; c++) {
				String k = keys[r][c];
				int kx = x + pad + c * (kw + gap);
				int bw = kw;
				if (r == 4 && c == 0) bw = 2 * kw + gap;
				else if (r == 4 && c == 1) continue;
				key(ui, kx, ky + r * (kh + gap), bw, kh, k);
			}
		}
	}

	private static void key(Ui ui, int x, int y, int w, int h, String k) {
		boolean hv = ui.hover(x, y, w, h);
		int bg, fg = Theme.TEXT;
		switch (k) {
			case "÷", "=" -> {
				bg = Theme.ACCENT;
				fg = 0xFFFFFFFF;
			}
			case "×", "−", "+" -> {
				bg = Theme.CALC_OP;
				fg = Theme.ACCENT_HI;
			}
			case "C", "±", "%" -> {
				bg = Theme.CALC_FUNC;
				fg = Theme.ACCENT_HI;
			}
			default -> bg = Theme.CALC_KEY;
		}
		if (hv) bg = Theme.lerp(bg, 0xFFFFFFFF, 0.14);
		ui.rrect(x, y, w, h, 4, bg);
		ui.textC(k, x + w / 2, y + (h - ui.lh()) / 2 + 1, fg);
		ui.hit(x, y, w, h, () -> press(k));
	}
}
