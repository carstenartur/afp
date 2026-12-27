# AFP für Java

Entwicklungszweig · Der gemeinsame Build enthält [PDF-Eingabe, PCL-Text, logische Struktur und XSL-FO](docs/document-jobs.md#additional-channels).

[English](README.md) · [Nutzerhandbuch](docs/user-guide.md) · [Entwicklerhandbuch](docs/developer-guide.md)

Mit dieser Java-25-Bibliothek kannst du AFP-Druckdaten seitenweise untersuchen und unterstützte Seiten als [PDF oder PDF/A-2b](docs/pdf.md), als SVG oder über Java2D ausgeben. Die Bibliothek ist experimentell. Ein strukturell gültiges Dokument kann Schrift- oder Bildressourcen benötigen, die der Leser noch nicht unterstützt.

**[AFP-Demo im Browser öffnen](https://carstenartur.github.io/afp/)** · [AFP-Demo mit drei Beispieldokumenten und eigenen Dateien](docs/browser-rendering.md#afp-gallery)

[npm @carstenhammer/afp](https://www.npmjs.com/package/@carstenhammer/afp) · [Zenodo · Alle Versionen](https://doi.org/10.5281/zenodo.25653171)

Die [Vorabversion 0.1.0-alpha.2](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.2) ist auf GitHub und über `npm install @carstenhammer/afp@0.1.0-alpha.2` erhältlich. Die [Versionshinweise](docs/releases/0.1.0-alpha.2.md) erklären die Unterschiede zum Entwicklungsstand.

[Gemeinsame Dokumentenverarbeitung](docs/document-jobs.md) mit JavaPostScript für PDF, einzelne SVG-Seiten und Rasterstreifen mit gemeinsamen Speichergrenzen.

## Entwicklungsstand

Der Zweig `dev/channel-adapters` enthält die mit JavaPostScript gemeinsam
genutzte Bibliothek [document-core](document-core/README.md). Sie ist mit
Java 21 baubar. Für AFP selbst wird Java 25 benötigt. Die veröffentlichte
Galerie und das npm-Paket können einen älteren Stand zeigen.

Der Leser verarbeitet unter anderem Overlays, Seitensegmente, ausgewählte
GOCA-Grafiken und [externe Ressourcenbibliotheken](docs/user-guide.md#supply-an-afp-resource-library).
Im Browser stehen JavaScript und WebAssembly GC zur Verfügung. Große Seiten
lassen sich [streifenweise ausgeben](docs/browser-rendering.md#raster-output).
Die [Messungen mit 600 dpi](docs/raster-600.md) dokumentieren Speicherbedarf,
Laufzeit und Bildvergleiche für die getesteten Dateien.

### AFP allein oder zusammen mit JavaPostScript

Für AFP allein genügt `mvn -B clean verify` mit Java 25. Das JAR enthält
den gemeinsamen Rendering-Code. Wer beide Interpreter in einer Anwendung
nutzt, baut sie im [gemeinsamen Maven-Reaktor](document-core/README.md#building-the-consumers).
So liegt der Kern nur einmal im Klassenpfad. Die Messreihe mit 1.250
PostScript- und EPS-Dateien gilt ausschließlich für diese Formate.
Die [AFP-Tests](docs/raster-600.md) nutzen einen eigenen Bestand.

## Erstes Beispiel

Für einen neuen lokalen Checkout benötigst du Git, JDK 25 und Maven 3.9 oder neuer. Wenn du bereits im Projektverzeichnis dieses Zweigs bist, beginne mit dem Maven-Befehl.

```sh
git clone --branch dev/channel-adapters https://github.com/carstenartur/afp.git
cd afp
mvn -B verify org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java
```

Öffne im ausgegebenen Verzeichnis die Datei `page-1.svg`. Das Beispiel zeichnet „Hello, AFP!“ auf eine Seite. Als zusätzliches Argument kannst du den Pfad zu einer eigenen AFP-Datei übergeben. Schriften für das Beispiel werden nur im Demo-Modus vorgegeben. Bei eigenen Dokumenten meldet der Leser fehlende Ressourcen.

## Komplexer Text

Mit der optionalen [HarfBuzz-Anbindung](docs/user-guide.md#shape-complex-unicode-text-with-harfbuzz) unterstützt UCT sprachabhängige Glyphen, Ligaturen, Kerning, kombinierende Zeichen und vertikale Schrift. [Variable Schriftachsen und Farbpaletten](docs/user-guide.md#select-variable-axes-and-color-palettes) stehen für UCT, TRN und GLC zur Verfügung. [Mehrfarbige Glyphen](docs/user-guide.md#advanced-color-glyphs) unterstützen auch COLR-v1-Verläufe und Mischmodi, statisches OpenType-SVG sowie PNG-, JPEG-, TIFF- und unkomprimierte Bitmaps. Die [lokale TeaVM-Vorschau](docs/browser-rendering.md) zeigt einzelne Seiten mit eingebetteten Schriften und Kollektionen, vertikalem Unicode-Text, GLC, variablen Schriften, vektoriellen Farbkompositionen, gemischten EBCDIC-Kodierungen, FOCA-Raster- und Type-1-Schriften sowie JPEG- und CCITT-Bildern. Der Standardmodus verwendet die Textverarbeitung des JDK.

## Entstehung

AFP ist eine eigenständige **Clean-Room-Implementierung, die mit KI-Unterstützung anhand der öffentlich zugänglichen Formatdokumentation entstanden ist**. Das Verhalten wurde mit Ausgabedateien anderer Software zur AFP-Erzeugung, insbesondere Apache FOP, sowie mit selbst erstellten Testdateien abgeglichen. Der [Herkunftsnachweis](docs/provenance.md) beschreibt die Prüfungen und ihre Grenzen.

Der Projektcode steht unter der [MIT-Lizenz](LICENSE). Für Schriften und Eingabedateien gelten eigene Nutzungsrechte. Bitte veröffentliche keine Kundendokumente in Issues oder Pull Requests.
