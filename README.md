# L1ghts Client – HugoSMP Market Intelligence (Fabric, Minecraft 26.3)

Client-Mod für Fabric. Analysiert das HugoSMP-Auction-House, findet Crafting-/Flip-Metas, bewertet Investments und
enthält den Chat **L1ghts AI**. Die Mod ist **rein passiv**: Sie liest nur Menüs, die du selbst öffnest, und führt
nie Käufe, Verkäufe oder Klicks aus. Keine Paketmanipulation, keine Umgehung von Anti-Cheat.
**UI öffnen: Right Shift** (in den Steuerungen änderbar). Close: Right Shift oder Esc.

> Prüfe die HugoSMP-Regeln, ob clientseitige Analyse-Mods erlaubt sind. Das Regelwerk kenne ich nicht.

## Status (ehrlich)

| Teil | Stand |
|---|---|
| Kern: Rechner, SQLite, Gewinn/ROI, Meta-Suche, Budgetplan, Investment, KI-Agent | **64 Selbsttests bestehen** (`scripts/run-selftest.sh`, Java 21) |
| Minecraft-Teil (Tasten, Container-Scanner, UI) | **nicht gegen echtes 26.3 kompiliert/gestartet** – nur gegen Platzhalter geprüft |
| HugoSMP-Parser | **Annahme**, bis Dump-Dateien kalibriert sind (`docs/PARSER_KALIBRIERUNG.md`) |
| Fertige JAR | **nicht enthalten**: die Build-Umgebung hier erreicht weder Fabric-Maven noch Mojang-Server. Bauen: unten |

## Voraussetzungen (laut offizieller Fabric-Beispielmod, Branch 26.3 / Fabric-Blog)

- Minecraft **26.3**, Fabric Loader **0.20.1**, Fabric API **0.166.2+26.3**
- **Java 25** (JDK), Loom `net.fabricmc.fabric-loom` (`1.19-SNAPSHOT` wie in der Beispielmod), Gradle 9.8.2 (Wrapper)
- Änderungen gegenüber 26.1: SDL statt GLFW (deshalb `InputConstants.KEY_RSHIFT`, keine GLFW-Konstanten),
  GUI-Zeichnen über `GuiGraphicsExtractor` / `extractRenderState`, Text-Eingabe über `EditBox` (meldet sich selbst am Text-Input an).
- Aktuelle Werte immer gegen https://fabricmc.net/develop prüfen und in `gradle.properties` eintragen.

## Bauen

```
./gradlew build          # Windows: gradlew.bat build
```
JAR: `build/libs/l1ghts-client-1.0.0.jar` (nicht die `-sources`-JAR). Nach `.minecraft/mods/` kopieren, zusammen mit
Fabric API für 26.3. SQLite wird per Jar-in-Jar mitgeliefert.

### Wenn der Build Fehler zeigt
Nicht verifizierte API-Stellen (ich konnte sie nur aus den Fabric-Doku-Beispielen ableiten):
1. `ui/L1ghtsScreen.java`: Signaturen `mouseClicked(MouseButtonEvent, boolean)`, `mouseScrolled(4 × double)`, `keyPressed(KeyEvent)`, Accessoren `event.x()/y()/button()/key()`.
2. `ui/L1ghtsScreen.java`: `input.extractRenderState(...)` (EditBox-Zeichnen), `this.minecraft.gui.setScreen(null)`.
3. `capture/ContainerScanner.java`: `slot.getItem()`, `ItemLore.lines()`, `BuiltInRegistries.ITEM.getKey(...)`, `st.isEnchanted()`.
4. `L1ghtsClient.java`: `ScreenKeyboardEvents.beforeKeyPress(...)`, `KeyMapping.Category.register(...)`.
Jede dieser Stellen ist eine Ein-Zeilen-Anpassung; Fehlermeldung des Compilers schicken, dann passe ich sie an.

## Erste Schritte im Spiel
1. Mod starten, **Right Shift** drücken.
2. Auction House, Sell- und Order-Menü öffnen (Daten werden passiv erfasst) → falls nichts erscheint: `docs/PARSER_KALIBRIERUNG.md`.
3. In **Settings** die Gebühren/Steuern eintragen und „Gebühren bestätigt“ einschalten. Ohne Eintrag sind Gewinne
   möglicherweise zu hoch (Standard 0 %), die UI warnt dann.
4. Mindestens 24 h Daten sammeln (Verkaufsdaten und Investment-Bewertung brauchen Historie).

## Funktionen

| Reiter | Inhalt |
|---|---|
| Dashboard | Marktüberblick, Top-10 Metas / Investments / Preisänderungen / Chancen |
| Auction House | alle Items, Filter, Sortierung, AH-Preis/Median/Schnitt, Sell/Order, Verkäufe/Tag, beste Verkaufsart |
| Crafting | Ketten bis Tiefe 3, Materialkosten, Gewinn/Stack, ROI, Liquidität, Produktionssimulation, „Papier-Profite“ |
| Investments | STRONG BUY…AVOID mit Faktoren, Preisniveau (z-Wert), Risiko, Prognose (als Heuristik markiert) |
| Meta Finder | Budget 1M–100M oder frei, Filter (Profit/ROI/Liquidität/Typ), Ranking, Budgetplan mit Reserve |
| Market History | Preis-/Angebotsverlauf 24 h/7/30 Tage/alles, verwandte Items |
| L1ghts AI | Chat, exakter Rechner, Datenfunktionen, austauschbares Modell |
| Settings | Budget, Gebühren, Parser, Modell, API-Key, Export/Import |

### Wie die Berechnungen funktionieren
- **Einkaufskosten**: günstigstes AH-Angebot je Stück, oder Kaufauftrag (bester Auftrag + Aufschlag), oder Crafting (rekursiv).
- **Erlös**: AH (günstigstes Angebot, abzüglich Unterbietung, Steuer, Einstellgebühr), Sell-Preis oder Order beliefern, je nach Gebühren.
- **Menge** = Minimum aus Budget (abzüglich Reserve), tatsächlich angebotener Materialmenge und beobachteter Nachfrage
  (Verkäufe/Tag × Horizont). Items ohne beobachtete Verkäufe erscheinen nur als „theoretisch“ mit Menge 0 und werden nie hoch gerankt.
- Geldrechnungen laufen mit `BigDecimal`. Statistiken (Median, Trend, Volatilität) mit `double`.
- **Unbekannt bleibt unbekannt**: fehlende Werte sind `n/a`/`?`, nichts wird geschätzt oder erfunden. Investment-Bewertung
  gibt es erst ab 6 Messpunkten über 24 h; sonst „KEINE AUSREICHENDEN DATEN“.
- Bekannte Grenzen: Materialien, die zwei Metas gleichzeitig brauchen, werden im Budgetplan nicht gegeneinander abgeglichen;
  Preiswirkung großer Mengen wird nur als Warnung angezeigt, nicht simuliert; das Order-Volumen ist unbekannt (Begrenzung `unknownDepthUnits`);
  mitgelieferte Rezepte (86) sind häufige Vanilla-Crafting-Rezepte, eigene in `config/l1ghts/recipes_custom.json`.

## L1ghts AI

Eine „eigene KI“ ist hier kein selbst trainiertes Sprachmodell. Architektur:
- `LlmProvider`-Schnittstelle, Standard-Implementierung für jede OpenAI-kompatible API (OpenAI, Anthropic-Kompatibilitätsendpunkt, Ollama, LM Studio …). Ein lokales Modell lässt sich als weitere Implementierung anbinden.
- `MarketTools`: 12 kontrollierte Funktionen, über die die KI **ausschließlich** auf gespeicherte Marktdaten zugreift
  (Preise, Historie, Metas, Investment, Budgetplan, Crafting, Unterbewertung, Nachfrage, Zusammenhänge, Datenstatus, Rechner).
- Systemprompt: keine erfundenen Werte, fehlende Daten benennen, Rechnen nur über `calculate`, Prognosen kennzeichnen.
- **Rechner**: `Calculator` (BigDecimal, `k/m/b`, `%`, `stacks`, `roi()`, `pct()` …). Reine Rechenausdrücke im Chat umgehen das Modell komplett (`64 × 85.000 = 5.440.000`).
- **Ohne Modell**: regelbasierter Modus für typische Fragen (Metas, Budget, Investment, Unterbewertung, Nachfrage, Rechnen).
- Einrichtung: Settings → `llmBaseUrl`, `llmModel`, API-Key. Beispiele: `https://api.openai.com/v1`, `http://localhost:11434/v1` (Ollama, lokal, keine Daten verlassen den PC).
  Bei Cloud-Modellen werden deine Marktdaten-Auszüge an den Anbieter gesendet.
- **API-Key**: nie im Quellcode, nie in `config.json`. Empfohlen: Umgebungsvariable `L1GHTS_API_KEY`. Alternativ in den Settings:
  AES-256-GCM verschlüsselte Datei in `config/l1ghts/`. Das schützt vor versehentlichem Teilen einzelner Dateien, **nicht**
  vor Schadsoftware mit Zugriff auf dein Benutzerkonto. Einen OS-Schlüsselbund-Zugriff gibt es nicht.

## Design
Schwarz/Anthrazit (`#0D0D12`), dunkles Grau, Lila-Akzent (`#8B5CF6`), Fenster mit Titelleiste und Seitenleiste wie unter macOS.
Alle Farben in `ui/Theme.java`. Es wird die Minecraft-Schrift verwendet (eigene Schrift nur per Resource-Pack möglich).

## Performance
DB, Parsing und Analyse laufen auf einem Hintergrund-Thread (`MarketService`). Auf dem Client-Thread werden nur Texte der
offenen Menüs kopiert (alle 10 Ticks, nur bei Änderung). Die UI zeichnet zuletzt berechnete, unveränderliche Ergebnisse.

## Daten
`config/l1ghts/`: `market.db` (SQLite), `config.json`, `dumps/`, `export/`, `import/market.json`, `recipes_custom.json`, `api-key.enc` + `.master.key`.
Historie wird nach `retentionDays` (365) bereinigt. Export/Import: Settings → „Daten exportieren/importieren“.

## Projektstruktur
```
src/main/java/com/l1ghts/client/   Kern ohne Minecraft: calc, analysis, storage, ai, config, model, util
src/client/java/com/l1ghts/client/ Minecraft: L1ghtsClient (Right Shift), capture/ContainerScanner, ui/*
src/test/java/.../SelfTest.java    64 Tests
```
