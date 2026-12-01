# Bauen in 4 Schritten (Windows)

1. JDK 25 installieren (https://adoptium.net/temurin/releases/ -> 25, JDK, .msi, "JAVA_HOME" + "PATH" anhaken).
2. Neues Terminal oeffnen: `java -version` und `javac -version` muessen 25 zeigen.
3. In den Ordner wechseln, in dem `gradlew.bat` liegt, dann:
   - Eingabeaufforderung: `gradlew.bat build`
   - PowerShell: `.\gradlew.bat build`
4. Fertige Mod: `build\libs\l1ghts-client-1.0.0.jar` in `.minecraft\mods\` kopieren
   (nicht die `-sources.jar`) und die Fabric API fuer 26.3 dazulegen.

Fehler? Die letzten 30 Zeilen der Ausgabe schicken.
