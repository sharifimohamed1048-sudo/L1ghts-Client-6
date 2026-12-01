# Parser-Kalibrierung für HugoSMP

Es gibt keine öffentlich dokumentierte HugoSMP-API. L1ghts Client liest deshalb nur das, was Minecraft ohnehin
anzeigt: Slots und Tooltip-Zeilen (Lore) eines Menüs, das **du selbst** öffnest. Wie HugoSMP Preise im Tooltip
schreibt, konnte ich nicht prüfen. Die Standard-Muster sind eine begründete Annahme (z. B. `Price: $1.5M`).
Bis sie an das echte Format angepasst sind, erfasst der Client möglicherweise nichts oder falsche Preise.

## Vorgehen (5 Minuten)

1. Öffne in Minecraft das Auction House, das Sell-Menü und das Order-Menü.
2. Drücke in jedem geöffneten Menü **F8** (Standard, in den Steuerungen änderbar: „Offenes Menü exportieren").
3. Im Chat erscheint `[L1ghts] Menü exportiert: ...`. Die Datei liegt in `config/l1ghts/dumps/`.
4. Öffne die Datei. Jeder Slot steht mit Item-ID, Anzahl und den Lore-Zeilen (`| ...`) da.
5. Passe in **Settings** an:
   - `ahTitleRegex`, `orderTitleRegex`, `sellTitleRegex`: passen auf den Menü-Titel (`TITLE:` in der Datei).
   - `pricePattern`: Regex mit **Gruppe 1 = Preis**. Beispiel für `Preis: 12.500 $` -> `(?i)preis\s*:\s*([0-9][0-9.,]*\s*(?:k|m|b|t)?)`.
   - `timePattern`: Gruppe 1 = Restzeit (`2d 4h 10m`, `23h`, `45m`).
   - `sellerPattern`: Gruppe 1 = Verkäufername.
   - `orderPriceIsPerUnit` / `sellPriceIsPerUnit`: Gilt der Preis je Stück oder für den ganzen Stack?
6. Öffne das Menü erneut. Im Reiter „Auction House“ sollten jetzt Items erscheinen.

Ich kann die Muster für dich anpassen, wenn du mir eine solche Dump-Datei schickst (Spielernamen vorher entfernen).

## Auswertung der Daten

| Größe | Quelle | Genauigkeit |
|---|---|---|
| AH-Preise, Angebote, Menge | aktive Angebote aus Scans | direkt gemessen, nur für gesehene Seiten |
| Verkäufe/Tag | Angebote, die in zwei aufeinanderfolgenden Scans derselben Ansicht fehlen | **Näherung**: kann auch Abbruch/Ablauf sein; Ablauf wird per Restzeit herausgefiltert, wenn sie lesbar ist |
| Sell-Preis | Sell-Menü | direkt gemessen |
| Order-Preis | höchster sichtbarer Kaufauftrag | direkt gemessen, Auftragsmenge unbekannt |
| Gebühren/Steuern | Settings | **müssen von dir eingetragen werden** (Standard 0 %) |

Ein Seitenwechsel im AH erzeugt keine Verkäufe: Die Erkennung verlangt, dass mindestens die Hälfte der zuvor
gesehenen Angebote in der Ansicht noch vorhanden ist.
