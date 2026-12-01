package com.l1ghts.client.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimaler JSON-Parser/-Writer ohne Abhaengigkeiten. Zahlen werden als Double geparst. */
public final class Json {
	private final String s;
	private int i;

	private Json(String s) {
		this.s = s;
	}

	public static Object parse(String text) {
		Json p = new Json(text);
		p.ws();
		Object v = p.value();
		p.ws();
		if (p.i != p.s.length()) throw p.err("Unerwartete Zeichen nach JSON-Wert");
		return v;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> parseObject(String text) {
		Object o = parse(text);
		if (!(o instanceof Map)) throw new IllegalArgumentException("JSON-Objekt erwartet");
		return (Map<String, Object>) o;
	}

	private IllegalArgumentException err(String m) {
		return new IllegalArgumentException("JSON-Fehler an Position " + i + ": " + m);
	}

	private void ws() {
		while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
	}

	private Object value() {
		if (i >= s.length()) throw err("Unerwartetes Ende");
		char c = s.charAt(i);
		switch (c) {
			case '{': return object();
			case '[': return array();
			case '"': return string();
			case 't': expect("true"); return Boolean.TRUE;
			case 'f': expect("false"); return Boolean.FALSE;
			case 'n': expect("null"); return null;
			default: return number();
		}
	}

	private void expect(String w) {
		if (!s.startsWith(w, i)) throw err("'" + w + "' erwartet");
		i += w.length();
	}

	private Map<String, Object> object() {
		Map<String, Object> m = new LinkedHashMap<>();
		i++;
		ws();
		if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
		while (true) {
			ws();
			String k = string();
			ws();
			if (i >= s.length() || s.charAt(i) != ':') throw err("':' erwartet");
			i++;
			ws();
			m.put(k, value());
			ws();
			if (i >= s.length()) throw err("Unerwartetes Ende");
			char c = s.charAt(i++);
			if (c == '}') return m;
			if (c != ',') throw err("',' oder '}' erwartet");
		}
	}

	private List<Object> array() {
		List<Object> l = new ArrayList<>();
		i++;
		ws();
		if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
		while (true) {
			ws();
			l.add(value());
			ws();
			if (i >= s.length()) throw err("Unerwartetes Ende");
			char c = s.charAt(i++);
			if (c == ']') return l;
			if (c != ',') throw err("',' oder ']' erwartet");
		}
	}

	private String string() {
		if (i >= s.length() || s.charAt(i) != '"') throw err("'\"' erwartet");
		i++;
		StringBuilder b = new StringBuilder();
		while (true) {
			if (i >= s.length()) throw err("String nicht beendet");
			char c = s.charAt(i++);
			if (c == '"') return b.toString();
			if (c == '\\') {
				if (i >= s.length()) throw err("Ungueltige Escape-Sequenz");
				char e = s.charAt(i++);
				switch (e) {
					case 'n': b.append('\n'); break;
					case 't': b.append('\t'); break;
					case 'r': b.append('\r'); break;
					case 'b': b.append('\b'); break;
					case 'f': b.append('\f'); break;
					case 'u':
						if (i + 4 > s.length()) throw err("Ungueltiges \\u");
						b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
						i += 4;
						break;
					default: b.append(e);
				}
			} else {
				b.append(c);
			}
		}
	}

	private Double number() {
		int st = i;
		while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
		if (st == i) throw err("Wert erwartet");
		return Double.valueOf(s.substring(st, i));
	}

	// ---------------------------------------------------------------- Writer

	public static String write(Object o) {
		StringBuilder b = new StringBuilder();
		write(o, b);
		return b.toString();
	}

	private static void write(Object o, StringBuilder b) {
		if (o == null) {
			b.append("null");
		} else if (o instanceof String str) {
			quote(str, b);
		} else if (o instanceof Boolean) {
			b.append(o);
		} else if (o instanceof Double d) {
			if (d.isNaN() || d.isInfinite()) b.append("null");
			else if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append(d.longValue());
			else b.append(d);
		} else if (o instanceof Float f) {
			write((double) f, b);
		} else if (o instanceof Number) {
			b.append(o);
		} else if (o instanceof Map<?, ?> m) {
			b.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : m.entrySet()) {
				if (!first) b.append(',');
				first = false;
				quote(String.valueOf(e.getKey()), b);
				b.append(':');
				write(e.getValue(), b);
			}
			b.append('}');
		} else if (o instanceof Iterable<?> it) {
			b.append('[');
			boolean first = true;
			for (Object x : it) {
				if (!first) b.append(',');
				first = false;
				write(x, b);
			}
			b.append(']');
		} else {
			quote(String.valueOf(o), b);
		}
	}

	private static void quote(String str, StringBuilder b) {
		b.append('"');
		for (int k = 0; k < str.length(); k++) {
			char c = str.charAt(k);
			switch (c) {
				case '"': b.append("\\\""); break;
				case '\\': b.append("\\\\"); break;
				case '\n': b.append("\\n"); break;
				case '\r': b.append("\\r"); break;
				case '\t': b.append("\\t"); break;
				default:
					if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
					else b.append(c);
			}
		}
		b.append('"');
	}

	// ---------------------------------------------------------------- Helfer

	public static Map<String, Object> obj(Object... kv) {
		Map<String, Object> m = new LinkedHashMap<>();
		for (int k = 0; k + 1 < kv.length; k += 2) m.put(String.valueOf(kv[k]), kv[k + 1]);
		return m;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> map(Object o) {
		return o instanceof Map ? (Map<String, Object>) o : null;
	}

	@SuppressWarnings("unchecked")
	public static List<Object> list(Object o) {
		return o instanceof List ? (List<Object>) o : null;
	}

	public static String str(Map<String, Object> m, String k, String def) {
		Object v = m == null ? null : m.get(k);
		return v instanceof String s ? s : def;
	}

	public static double num(Map<String, Object> m, String k, double def) {
		Object v = m == null ? null : m.get(k);
		return v instanceof Number n ? n.doubleValue() : def;
	}

	public static boolean bool(Map<String, Object> m, String k, boolean def) {
		Object v = m == null ? null : m.get(k);
		return v instanceof Boolean b ? b : def;
	}
}
