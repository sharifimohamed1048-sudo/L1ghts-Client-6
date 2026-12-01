package com.l1ghts.client.config;

import com.l1ghts.client.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Alle Einstellungen. Wird als JSON unter config/l1ghts/config.json gespeichert. Enthaelt NIE API-Keys. */
public final class L1ghtsConfig {
	// --- Budget & Strategie
	public double budget = 10_000_000;
	public double horizonDays = 3;
	public double minRoiPct = 2;
	public double reservePct = 10;
	public int maxCraftDepth = 3;
	public int unknownDepthUnits = 64;

	// --- Gebuehren (Server-spezifisch, MUSS vom Spieler geprueft werden)
	public boolean feesConfirmed = false;
	public double ahSaleTaxPct = 0;
	public double ahListingFeePct = 0;
	public double orderTaxPct = 0;
	public double npcTaxPct = 0;
	public double undercutPct = 0;
	public double orderBidPremiumPct = 1;

	// --- Daten
	public int maxDataAgeMinutes = 180;
	public boolean assumeGoneIsSale = true;
	public int missThreshold = 2;
	public double minGoneRemainingMinutes = 60;
	public boolean includeSpecialItems = false;
	public int retentionDays = 365;

	// --- Erfassung (Parser-Kalibrierung, siehe docs/PARSER_KALIBRIERUNG.md)
	public boolean captureEnabled = true;
	public int scanIntervalTicks = 10;
	public String ahTitleRegex = "(?i)auction|auktion|\\bah\\b";
	public String orderTitleRegex = "(?i)order|auftr";
	public String sellTitleRegex = "(?i)sell|verkauf|shop";
	public String pricePattern = "(?i)(?:price|preis|cost|kosten)\\s*[:：]\\s*[$€]?\\s*([0-9][0-9.,]*\\s*(?:k|m|b|t|mio|mrd)?)";
	public String timePattern = "(?i)(?:time\\s*left|expires?(?:\\s*in)?|l(?:ä|ae)uft\\s*ab|verbleibend|remaining)\\s*[:：]?\\s*(.+)";
	public String sellerPattern = "(?i)(?:seller|verk(?:ä|ae)ufer)\\s*[:：]\\s*(\\S+)";
	public boolean orderPriceIsPerUnit = true;
	public boolean sellPriceIsPerUnit = true;

	// --- KI
	public String llmBaseUrl = "";
	public String llmModel = "";
	public int llmTimeoutSeconds = 60;

	public static L1ghtsConfig load(Path file) {
		L1ghtsConfig c = new L1ghtsConfig();
		try {
			if (Files.exists(file)) c.applyJson(Json.parseObject(Files.readString(file, StandardCharsets.UTF_8)));
		} catch (IOException | RuntimeException e) {
			System.err.println("[L1ghts] config.json konnte nicht gelesen werden, Standardwerte aktiv: " + e.getMessage());
		}
		return c;
	}

	public void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		StringBuilder b = new StringBuilder("{\n");
		int n = 0, total = toMap().size();
		for (var e : toMap().entrySet()) {
			b.append("  ").append(Json.write(e.getKey())).append(": ").append(Json.write(e.getValue()));
			b.append(++n < total ? ",\n" : "\n");
		}
		b.append("}\n");
		Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<>();
		try {
			for (var f : L1ghtsConfig.class.getFields()) {
				if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
				m.put(f.getName(), f.get(this));
			}
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
		return m;
	}

	public void applyJson(Map<String, Object> m) {
		for (var f : L1ghtsConfig.class.getFields()) {
			if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
			Object v = m.get(f.getName());
			if (v == null) continue;
			try {
				Class<?> t = f.getType();
				if (t == double.class && v instanceof Number n) f.setDouble(this, n.doubleValue());
				else if (t == int.class && v instanceof Number n) f.setInt(this, n.intValue());
				else if (t == boolean.class && v instanceof Boolean b) f.setBoolean(this, b);
				else if (t == String.class && v instanceof String s) f.set(this, s);
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	/** Setzt einen Wert anhand des Feldnamens aus einer Texteingabe (fuer die Settings-UI). */
	public boolean set(String field, String text) {
		try {
			var f = L1ghtsConfig.class.getField(field);
			Class<?> t = f.getType();
			if (t == double.class) {
				var v = com.l1ghts.client.util.Money.parse(text);
				if (v == null) return false;
				f.setDouble(this, v.doubleValue());
			} else if (t == int.class) {
				var v = com.l1ghts.client.util.Money.parse(text);
				if (v == null) return false;
				f.setInt(this, v.intValue());
			} else if (t == boolean.class) {
				f.setBoolean(this, text.equalsIgnoreCase("true") || text.equals("1") || text.equalsIgnoreCase("ja"));
			} else {
				f.set(this, text);
			}
			return true;
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}
}
