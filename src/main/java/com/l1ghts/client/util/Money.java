package com.l1ghts.client.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parsen und Formatieren von Geldbetraegen (1.5M, 2,5 Mio, 10k, 1.234.567, $1,234.50). */
public final class Money {
	private static final Pattern P = Pattern.compile(
		"^\\s*[$€]?\\s*([0-9][0-9.,]*)\\s*(k|tsd|m|mio|mil|million|millionen|b|mrd|bn|t)?\\s*[$€]?\\s*$",
		Pattern.CASE_INSENSITIVE);

	private Money() {}

	public static BigDecimal multiplier(String suffix) {
		if (suffix == null || suffix.isEmpty()) return BigDecimal.ONE;
		switch (suffix.toLowerCase(Locale.ROOT)) {
			case "k": case "tsd": return BigDecimal.valueOf(1_000L);
			case "m": case "mio": case "mil": case "million": case "millionen": return BigDecimal.valueOf(1_000_000L);
			case "b": case "mrd": case "bn": return BigDecimal.valueOf(1_000_000_000L);
			case "t": return BigDecimal.valueOf(1_000_000_000_000L);
			default: return BigDecimal.ONE;
		}
	}

	/** Normalisiert Dezimal-/Tausendertrenner. Gibt null zurueck, wenn nicht parsebar. */
	public static BigDecimal parseNumber(String raw) {
		if (raw == null) return null;
		String t = raw.trim();
		if (t.isEmpty()) return null;
		boolean hasDot = t.indexOf('.') >= 0, hasComma = t.indexOf(',') >= 0;
		String norm;
		if (hasDot && hasComma) {
			// Das zuletzt vorkommende Zeichen ist der Dezimaltrenner.
			boolean decimalIsComma = t.lastIndexOf(',') > t.lastIndexOf('.');
			norm = decimalIsComma ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
		} else if (hasComma) {
			norm = t.matches("\\d{1,3}(,\\d{3})+") ? t.replace(",", "") : t.replace(',', '.');
		} else if (hasDot) {
			// "85.000" und "1.234.567" = Tausenderpunkte (deutsche Schreibweise), "1.5" und "0.250" = Dezimal.
			norm = t.matches("[1-9]\\d{0,2}(\\.\\d{3})+") ? t.replace(".", "") : t;
		} else {
			norm = t;
		}
		try {
			return new BigDecimal(norm);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Parst z.B. "1.5M". Gibt null zurueck, wenn nicht parsebar. */
	public static BigDecimal parse(String text) {
		if (text == null) return null;
		Matcher m = P.matcher(text);
		if (!m.matches()) return null;
		BigDecimal n = parseNumber(m.group(1));
		if (n == null) return null;
		return n.multiply(multiplier(m.group(2)));
	}

	public static String format(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v)) return "n/a";
		double a = Math.abs(v);
		String sign = v < 0 ? "-" : "";
		if (a >= 1e12) return sign + trim(a / 1e12) + "T";
		if (a >= 1e9) return sign + trim(a / 1e9) + "B";
		if (a >= 1e6) return sign + trim(a / 1e6) + "M";
		if (a >= 1e4) return sign + trim(a / 1e3) + "k";
		if (a >= 100 || a == Math.rint(a)) return sign + String.format(Locale.ROOT, "%.0f", a);
		return sign + String.format(Locale.ROOT, "%.2f", a);
	}

	public static String format(BigDecimal v) {
		return format(v.doubleValue());
	}

	/** Exakte Darstellung mit Tausenderpunkten, ohne Kuerzel. */
	public static String exact(BigDecimal v) {
		BigDecimal r = v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
		if (r.scale() < 0) r = r.setScale(0);
		String s = r.toPlainString();
		String[] parts = s.split("\\.");
		StringBuilder ip = new StringBuilder();
		String digits = parts[0];
		boolean neg = digits.startsWith("-");
		if (neg) digits = digits.substring(1);
		for (int k = 0; k < digits.length(); k++) {
			if (k > 0 && (digits.length() - k) % 3 == 0) ip.append('.');
			ip.append(digits.charAt(k));
		}
		return (neg ? "-" : "") + ip + (parts.length > 1 ? "," + parts[1] : "");
	}

	private static String trim(double d) {
		String s = String.format(Locale.ROOT, "%.2f", d);
		if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s;
	}

	public static String pct(double v) {
		if (Double.isNaN(v) || Double.isInfinite(v)) return "n/a";
		return String.format(Locale.ROOT, "%+.1f%%", v);
	}
}
