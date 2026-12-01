package com.l1ghts.client.ui.panels;

import com.l1ghts.client.L1ghts;
import com.l1ghts.client.ai.SecretStore;
import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.l1ghts.client.ui.Panel;
import com.l1ghts.client.ui.Theme;
import com.l1ghts.client.ui.Ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Einstellungen: Budget, Gebuehren, Parser-Muster, KI-Modell, API-Key, Daten-Export/-Import. */
public final class SettingsPanel extends Panel {
	private record Field(String key, String label, String help) {}

	private static final String API_KEY = "@apiKey";

	private static final Field[] FIELDS = {
		new Field("budget", "Budget", "Kapital fuer Metas, z.B. 40m"),
		new Field("feesConfirmed", "Gebuehren bestaetigt", "An, sobald die Raten unten stimmen"),
		new Field("ahSaleTaxPct", "AH-Verkaufssteuer %", "Prozent vom Verkaufspreis"),
		new Field("ahListingFeePct", "AH-Einstellgebuehr %", "Prozent vom Verkaufspreis"),
		new Field("orderTaxPct", "Order-Steuer %", "Prozent beim Beliefern"),
		new Field("npcTaxPct", "Sell-Shop-Steuer %", "Prozent beim Sell-Verkauf"),
		new Field("undercutPct", "AH-Unterbietung %", "wie weit unter dem guenstigsten Angebot du einstellst"),
		new Field("orderBidPremiumPct", "Order-Aufschlag %", "Aufschlag auf den besten Kaufauftrag beim Einkauf per Order"),
		new Field("minRoiPct", "Mindest-ROI % (Plan)", "Metas darunter werden nicht eingeplant"),
		new Field("reservePct", "Reserve % (Plan)", "nicht investierter Anteil"),
		new Field("horizonDays", "Nachfrage-Horizont (Tage)", "Verkaufszeitraum fuer die Mengenbegrenzung"),
		new Field("maxCraftDepth", "Max. Crafting-Tiefe", "Verarbeitungsschritte in einer Kette"),
		new Field("unknownDepthUnits", "Menge bei unbekannter Tiefe", "Begrenzung fuer Orders/unbekannte Nachfrage"),
		new Field("maxDataAgeMinutes", "Max. Datenalter (min)", "aeltere Angebote zaehlen nicht mehr"),
		new Field("captureEnabled", "Erfassung aktiv", "passives Auslesen geoeffneter Menues"),
		new Field("includeSpecialItems", "Verzauberte/umbenannte Items", "in Statistiken einbeziehen"),
		new Field("assumeGoneIsSale", "Verschwunden = verkauft", "verschwundene Angebote als Verkauf werten"),
		new Field("orderPriceIsPerUnit", "Order-Preis je Stueck", "aus: Preis gilt fuer den ganzen Stack"),
		new Field("sellPriceIsPerUnit", "Sell-Preis je Stueck", "aus: Preis gilt fuer den ganzen Stack"),
		new Field("ahTitleRegex", "Titel: Auction House", "Regex fuer den Menue-Titel"),
		new Field("orderTitleRegex", "Titel: Orders", "Regex fuer den Menue-Titel"),
		new Field("sellTitleRegex", "Titel: Sell", "Regex fuer den Menue-Titel"),
		new Field("pricePattern", "Preis-Muster", "Regex, Gruppe 1 = Preis"),
		new Field("timePattern", "Restzeit-Muster", "Regex, Gruppe 1 = Dauer (2d 4h 10m)"),
		new Field("sellerPattern", "Verkaeufer-Muster", "Regex, Gruppe 1 = Name"),
		new Field("llmBaseUrl", "KI: Basis-URL", "z.B. https://api.openai.com/v1 oder http://localhost:11434/v1"),
		new Field("llmModel", "KI: Modellname", "Modell-ID des Anbieters"),
		new Field(API_KEY, "KI: API-Key", "wird verschluesselt gespeichert, nie in config.json"),
	};

	private String editing;
	private String status = "";
	private int scroll = 0;

	public SettingsPanel(L1ghtsScreen scr) {
		super(scr);
	}

	@Override
	public String name() {
		return "Settings";
	}

	@Override
	public boolean scroll(double mx, double my, double dy) {
		scroll = (int) Math.max(0, Math.min(Math.max(0, FIELDS.length - 6), scroll - Math.signum(dy) * 2));
		return true;
	}

	@Override
	public void onEnter() {
		if (editing == null) return;
		String v = scr.inputText().trim();
		L1ghtsConfig cfg = svc.cfg;
		if (API_KEY.equals(editing)) {
			try {
				if (v.isEmpty()) {
					L1ghts.secrets.clear();
					status = "API-Key geloescht.";
				} else {
					L1ghts.secrets.set(v);
					status = "API-Key verschluesselt gespeichert.";
				}
			} catch (IOException e) {
				status = "Key konnte nicht gespeichert werden: " + e.getMessage();
			}
		} else if (cfg.set(editing, v)) {
			svc.saveConfig();
			svc.requestRefresh();
			status = "Gespeichert: " + editing;
		} else {
			status = "Ungueltiger Wert fuer " + editing;
		}
		editing = null;
		scr.setInput("");
	}

	private String valueOf(Field f) {
		if (API_KEY.equals(f.key())) {
			SecretStore s = L1ghts.secrets;
			return s.fromEnvironment() ? "gesetzt (Umgebungsvariable " + SecretStore.ENV + ")" : s.has() ? "gespeichert (verschluesselt)" : "nicht gesetzt";
		}
		Map<String, Object> m = svc.cfg.toMap();
		Object v = m.get(f.key());
		if (v instanceof Double d) return d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d);
		return String.valueOf(v);
	}

	@Override
	public void render(Ui ui, int x, int y, int w, int h) {
		ui.title("Einstellungen", x, y, Theme.TEXT);
		ui.text(ui.fit(status, w - 200), x + 100, y, Theme.ACCENT_HI);
		int rowH = 24, top = y + 16;
		int visible = Math.max(1, (h - 16 - 76) / rowH);
		ui.card(x, top, w, visible * rowH + 6);
		int ry = top + 4;
		for (int i = scroll; i < Math.min(FIELDS.length, scroll + visible); i++) {
			Field f = FIELDS[i];
			boolean isEdit = f.key().equals(editing);
			ui.text(f.label(), x + 10, ry + 3, Theme.TEXT);
			ui.text(ui.fit(f.help(), w / 2 - 20), x + 10, ry + 13, Theme.FAINT);
			Object cur = svc.cfg.toMap().get(f.key());
			if (cur instanceof Boolean b) {
				final String key = f.key();
				ui.button(x + w - 150, ry + 2, 60, 18, b ? "AN" : "AUS", b, () -> {
					svc.cfg.set(key, b ? "false" : "true");
					svc.saveConfig();
					svc.requestRefresh();
				});
			} else {
				String shown = ui.fit(valueOf(f), w / 2 - 90);
				ui.textR(shown, x + w - 100, ry + 8, isEdit ? Theme.AMBER : Theme.ACCENT_HI);
				final String key = f.key();
				ui.button(x + w - 90, ry + 2, 80, 18, isEdit ? "Eingabe..." : "Aendern", isEdit, () -> {
					editing = key;
					scr.setInput(API_KEY.equals(key) ? "" : String.valueOf(svc.cfg.toMap().get(key) instanceof Double d && d == Math.rint(d) ? (Object) d.longValue() : svc.cfg.toMap().get(key)));
					scr.focusInput();
				});
			}
			ry += rowH;
		}
		if (FIELDS.length > visible) ui.text("Mausrad: weitere Einstellungen (" + (scroll + 1) + "-" + Math.min(FIELDS.length, scroll + visible) + " von " + FIELDS.length + ")", x + 10, top + visible * rowH + 10, Theme.FAINT);

		int by = y + h - 56;
		if (editing != null) scr.input(x, by - 26, w, 20, "Neuer Wert, Enter = speichern (leer + Enter beim Key = loeschen)");
		ui.button(x, by, 150, 20, "Daten exportieren", false, this::export);
		ui.button(x + 158, by, 150, 20, "Daten importieren", false, this::imp);
		ui.button(x + 316, by, 170, 20, "Jetzt neu berechnen", false, () -> {
			svc.requestRefresh();
			status = "Analyse wird neu berechnet.";
		});
		ui.text("Ordner: " + L1ghts.dir, x, by + 28, Theme.FAINT);
		ui.text("Import-Datei: " + L1ghts.dir.resolve("import").resolve("market.json").getFileName() + " im Ordner import/", x, by + 39, Theme.FAINT);
	}

	private void export() {
		svc.async(() -> {
			try {
				Path f = L1ghts.dir.resolve("export").resolve("market-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json");
				svc.db.exportJson(f);
				status = "Exportiert: export/" + f.getFileName();
			} catch (IOException | RuntimeException e) {
				status = "Export fehlgeschlagen: " + e.getMessage();
			}
		});
	}

	private void imp() {
		svc.async(() -> {
			try {
				Path f = L1ghts.dir.resolve("import").resolve("market.json");
				if (!Files.exists(f)) {
					status = "Keine Datei import/market.json gefunden.";
					return;
				}
				int n = svc.db.importJson(f);
				svc.refreshNow();
				status = "Import: " + n + " Zeilen uebernommen.";
			} catch (IOException | RuntimeException e) {
				status = "Import fehlgeschlagen: " + e.getMessage();
			}
		});
	}
}
