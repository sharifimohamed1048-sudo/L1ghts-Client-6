package com.l1ghts.client.calc;

import com.l1ghts.client.util.Money;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministischer Rechner (kein KI-Schaetzen). Rekursiver Abstieg auf BigDecimal.
 *
 * Unterstuetzt: + - * / ^ ( ), x und × und ÷, Prozent ("15%"), Suffixe k/m/b/t ("40m", "1,5 Mio"),
 * "stack(s)" (=64), Konstanten, Funktionen:
 *   sqrt, abs, round, floor, ceil, min, max, pow,
 *   pct(teil; ganzes)        -> teil/ganzes*100
 *   roi(kosten; erloes)      -> (erloes-kosten)/kosten*100
 *   growth(alt; neu)         -> (neu-alt)/alt*100
 *   profit(kosten; erloes)   -> erloes-kosten
 * Funktionsargumente werden mit ';' getrennt (',' ist Dezimaltrenner moeglich).
 */
public final class Calculator {
	public static final MathContext MC = MathContext.DECIMAL128;

	public static final class CalcException extends RuntimeException {
		public CalcException(String m) {
			super(m);
		}
	}

	private final String src;
	private int pos;

	private Calculator(String src) {
		this.src = src;
	}

	public static BigDecimal eval(String expression) {
		if (expression == null || expression.isBlank()) throw new CalcException("Leerer Ausdruck");
		Calculator c = new Calculator(normalize(expression));
		BigDecimal v = c.parseExpr();
		c.skip();
		if (c.pos < c.src.length()) throw new CalcException("Unerwartetes Zeichen '" + c.src.charAt(c.pos) + "' an Position " + (c.pos + 1));
		return v;
	}

	/** Wertet aus und formatiert das Ergebnis exakt (kein Kuerzel). */
	public static String evalFormatted(String expression) {
		return plain(eval(expression));
	}

	public static String plain(BigDecimal v) {
		BigDecimal r = v.round(new MathContext(30, RoundingMode.HALF_UP));
		if (r.signum() == 0) return "0";
		r = r.stripTrailingZeros();
		if (r.scale() > 8) r = r.setScale(8, RoundingMode.HALF_UP).stripTrailingZeros();
		return r.toPlainString();
	}

	private static String normalize(String e) {
		String s = e.trim()
			.replace('×', '*').replace('·', '*').replace('÷', '/').replace('−', '-').replace('–', '-')
			.replace("\u00a0", " ");
		// " x " zwischen Zahlen als Multiplikation: "64 x 85.000"
		s = s.replaceAll("(?<=[0-9)])\\s+[xX]\\s+(?=[0-9(])", " * ");
		s = s.replaceAll("(?i)\\bmal\\b", "*").replaceAll("(?i)\\bgeteilt durch\\b", "/").replaceAll("(?i)\\bplus\\b", "+").replaceAll("(?i)\\bminus\\b", "-");
		return s;
	}

	private void skip() {
		while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
	}

	private boolean eat(char c) {
		skip();
		if (pos < src.length() && src.charAt(pos) == c) {
			pos++;
			return true;
		}
		return false;
	}

	private BigDecimal parseExpr() {
		BigDecimal v = parseTerm();
		while (true) {
			if (eat('+')) v = v.add(parseTerm(), MC);
			else if (eat('-')) v = v.subtract(parseTerm(), MC);
			else return v;
		}
	}

	private BigDecimal parseTerm() {
		BigDecimal v = parsePower();
		while (true) {
			if (eat('*')) {
				v = v.multiply(parsePower(), MC);
			} else if (eat('/')) {
				BigDecimal d = parsePower();
				if (d.signum() == 0) throw new CalcException("Division durch 0");
				v = v.divide(d, MC);
			} else {
				return v;
			}
		}
	}

	private BigDecimal parsePower() {
		BigDecimal base = parseUnary();
		if (eat('^')) return pow(base, parsePower());
		return base;
	}

	private static BigDecimal pow(BigDecimal b, BigDecimal e) {
		if (e.stripTrailingZeros().scale() <= 0 && e.abs().compareTo(BigDecimal.valueOf(1000)) <= 0) {
			int n = e.intValueExact();
			if (n >= 0) return b.pow(n, MC);
			if (b.signum() == 0) throw new CalcException("0 hoch negative Zahl");
			return BigDecimal.ONE.divide(b.pow(-n, MC), MC);
		}
		double r = Math.pow(b.doubleValue(), e.doubleValue());
		if (Double.isNaN(r) || Double.isInfinite(r)) throw new CalcException("Potenz nicht berechenbar");
		return new BigDecimal(r, MC);
	}

	private BigDecimal parseUnary() {
		if (eat('-')) return parseUnary().negate();
		if (eat('+')) return parseUnary();
		return parsePostfix();
	}

	private BigDecimal parsePostfix() {
		BigDecimal v = parsePrimary();
		while (true) {
			skip();
			if (pos < src.length() && src.charAt(pos) == '%') {
				pos++;
				v = v.divide(BigDecimal.valueOf(100), MC);
				if (matchWord("of") || matchWord("von")) v = v.multiply(parsePower(), MC);
			} else if (matchWord("stacks") || matchWord("stack")) {
				v = v.multiply(BigDecimal.valueOf(64), MC);
			} else {
				return v;
			}
		}
	}

	private boolean matchWord(String w) {
		skip();
		if (src.regionMatches(true, pos, w, 0, w.length())) {
			int end = pos + w.length();
			if (end >= src.length() || !Character.isLetter(src.charAt(end))) {
				pos = end;
				return true;
			}
		}
		return false;
	}

	private BigDecimal parsePrimary() {
		skip();
		if (pos >= src.length()) throw new CalcException("Zahl erwartet");
		char c = src.charAt(pos);
		if (c == '(') {
			pos++;
			BigDecimal v = parseExpr();
			if (!eat(')')) throw new CalcException("')' fehlt");
			return v;
		}
		if (Character.isDigit(c) || c == '.' || c == ',') return parseNumber();
		if (Character.isLetter(c)) return parseName();
		throw new CalcException("Unerwartetes Zeichen '" + c + "'");
	}

	private BigDecimal parseNumber() {
		int st = pos;
		while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.' || src.charAt(pos) == ',')) {
			if ((src.charAt(pos) == '.' || src.charAt(pos) == ',')
				&& (pos + 1 >= src.length() || !Character.isDigit(src.charAt(pos + 1)))) break;
			pos++;
		}
		BigDecimal n = Money.parseNumber(src.substring(st, pos));
		if (n == null) throw new CalcException("Ungueltige Zahl '" + src.substring(st, pos) + "'");
		int save = pos;
		String[] words = {"millionen", "million", "mio", "mrd", "tsd", "mil", "bn"};
		for (String w : words) {
			if (matchWord(w)) return n.multiply(Money.multiplier(w), MC);
		}
		pos = save;
		if (pos < src.length()) {
			char s = Character.toLowerCase(src.charAt(pos));
			boolean nextIsLetter = pos + 1 < src.length() && Character.isLetter(src.charAt(pos + 1));
			if ((s == 'k' || s == 'm' || s == 'b' || s == 't') && !nextIsLetter) {
				pos++;
				return n.multiply(Money.multiplier(String.valueOf(s)), MC);
			}
		}
		return n;
	}

	private BigDecimal parseName() {
		int st = pos;
		while (pos < src.length() && (Character.isLetterOrDigit(src.charAt(pos)) || src.charAt(pos) == '_')) pos++;
		String name = src.substring(st, pos).toLowerCase(Locale.ROOT);
		skip();
		if (pos < src.length() && src.charAt(pos) == '(') {
			pos++;
			List<BigDecimal> args = new ArrayList<>();
			skip();
			if (!eat(')')) {
				do {
					args.add(parseExpr());
				} while (eat(';'));
				if (!eat(')')) throw new CalcException("')' fehlt bei " + name);
			}
			return call(name, args);
		}
		switch (name) {
			case "stack": case "stacks": return BigDecimal.valueOf(64);
			case "pi": return new BigDecimal(Math.PI, MC);
			case "e": return new BigDecimal(Math.E, MC);
			default: throw new CalcException("Unbekannter Name '" + name + "'");
		}
	}

	private static void need(List<BigDecimal> a, int n, String f) {
		if (a.size() != n) throw new CalcException(f + " erwartet " + n + " Argument(e)");
	}

	private static BigDecimal call(String f, List<BigDecimal> a) {
		switch (f) {
			case "sqrt": {
				need(a, 1, f);
				if (a.get(0).signum() < 0) throw new CalcException("Wurzel aus negativer Zahl");
				return a.get(0).sqrt(MC);
			}
			case "abs": need(a, 1, f); return a.get(0).abs();
			case "round":
				if (a.size() == 1) return a.get(0).setScale(0, RoundingMode.HALF_UP);
				need(a, 2, f);
				return a.get(0).setScale(a.get(1).intValue(), RoundingMode.HALF_UP);
			case "floor": need(a, 1, f); return a.get(0).setScale(0, RoundingMode.FLOOR);
			case "ceil": need(a, 1, f); return a.get(0).setScale(0, RoundingMode.CEILING);
			case "pow": need(a, 2, f); return pow(a.get(0), a.get(1));
			case "min": if (a.isEmpty()) throw new CalcException("min braucht Argumente"); return a.stream().reduce(BigDecimal::min).get();
			case "max": if (a.isEmpty()) throw new CalcException("max braucht Argumente"); return a.stream().reduce(BigDecimal::max).get();
			case "pct":
				need(a, 2, f);
				if (a.get(1).signum() == 0) throw new CalcException("Division durch 0");
				return a.get(0).divide(a.get(1), MC).multiply(BigDecimal.valueOf(100), MC);
			case "roi":
				need(a, 2, f);
				if (a.get(0).signum() == 0) throw new CalcException("Kosten sind 0");
				return a.get(1).subtract(a.get(0)).divide(a.get(0), MC).multiply(BigDecimal.valueOf(100), MC);
			case "growth":
				need(a, 2, f);
				if (a.get(0).signum() == 0) throw new CalcException("Ausgangswert ist 0");
				return a.get(1).subtract(a.get(0)).divide(a.get(0), MC).multiply(BigDecimal.valueOf(100), MC);
			case "profit": need(a, 2, f); return a.get(1).subtract(a.get(0));
			default: throw new CalcException("Unbekannte Funktion '" + f + "'");
		}
	}

	/** Heuristik: Ist der Text ein auswertbarer Rechenausdruck mit mindestens einem Operator/einer Funktion? */
	public static boolean looksLikeMath(String text) {
		String t = text.trim();
		if (t.isEmpty() || !t.matches(".*[0-9].*")) return false;
		if (!t.matches(".*[-+*/^×÷%x(].*") && !t.toLowerCase(Locale.ROOT).matches(".*(stack|mal|plus|minus).*")) return false;
		try {
			eval(t);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}
}
