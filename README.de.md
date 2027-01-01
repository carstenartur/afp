# AFP für Java

**AFP- und PPML-Druckaufträge mit Java 25 und im Browser verarbeiten**

Prüfe AFP-Datenströme, vergleiche Druckaufträge und exportiere Seiten als PDF
oder SVG. Mit dem Browser-Viewer kannst du lokale Dateien ohne Java-Installation
untersuchen. Für PostScript und EPS nutzt du [JavaPostScript](https://github.com/carstenartur/JavaPostScript).
Beide Projekte verwenden das Seitenmodell von [Document Core](https://github.com/carstenartur/document-core).

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![Browser preview](https://github.com/carstenartur/afp/actions/workflows/browser.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/browser.yml)
[![Apache FOP](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![npm](https://img.shields.io/npm/v/%40carstenhammer%2Fafp?logo=npm&label=npm)](https://www.npmjs.com/package/@carstenhammer/afp)
[![MIT](https://img.shields.io/badge/license-MIT-147369.svg)](LICENSE)
[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25653171.svg)](https://doi.org/10.5281/zenodo.25653171)

Mit **AFP for Java** kannst du Druckaufträge im Format Advanced Function Presentation (AFP) prüfen, Seiten vergleichen und PDFs erzeugen. Der Java-Leser liefert jede Seite, sobald sie bereit ist. Im Browser kannst du ohne Installation Text suchen, Fehler bis zum ursprünglichen Datenfeld verfolgen und eigene Dateien lokal öffnen.

Für den **variablen Datendruck** kannst du auf `main` auch [PPML-Aufträge erstellen und lesen](docs/ppml.md). Der [Seriendruck in der Galerie](https://carstenartur.github.io/afp/?sample=muster) zeigt, wie zwei Empfänger dieselbe Grafik nutzen. Die veröffentlichte Version `0.1.0-alpha.3` auf GitHub und npm enthält noch kein PPML.

**[Galerie öffnen](https://carstenartur.github.io/afp/)** · [Lizenz](#lizenz) · [Formate](docs/compatibility.md#formats-at-a-glance) · [Schnellstart](#die-erste-seite-rendern) · [Dokumentation](https://carstenartur.github.io/afp/docs/) · [Anleitungen im Quellbaum](docs/README.md) · [npm](docs/npm.md) · [Versionen](#welche-version-brauche-ich) · [English](README.md)

| [Fahrkarte](https://carstenartur.github.io/afp/?sample=reise) | [Museumsprogramm](https://carstenartur.github.io/afp/?sample=stadt) | [Messreihe](https://carstenartur.github.io/afp/?sample=meer) | [Seriendruck](https://carstenartur.github.io/afp/?sample=muster) |
| :--- | :--- | :--- | :--- |
| [![Grüne Hügellandschaft](https://carstenartur.github.io/afp/samples/reise.png)](https://carstenartur.github.io/afp/samples/reise.afp) | [![Stadt im Abendlicht](https://carstenartur.github.io/afp/samples/stadt.png)](https://carstenartur.github.io/afp/samples/stadt.afp) | [![Sonnenuntergang am Meer](https://carstenartur.github.io/afp/samples/meer.png)](https://carstenartur.github.io/afp/samples/meer.afp) | [![Kreise auf Türkis](https://carstenartur.github.io/afp/samples/muster.png)](https://carstenartur.github.io/afp/samples/muster.zip) |
| AFP · 2 Seiten | AFP · 1 Seite | AFP · 1.000 Seiten | PPML · 2 Empfänger |

Der Titel öffnet das Beispiel. Das Bild lädt die zugehörige Datei herunter. Wähle im Seriendruck **Dokument 2**, um direkt zu Seite 3 zu springen. Der [vollständige Viewer](https://carstenartur.github.io/afp/viewer.html) unterstützt auch externe AFP-Ressourcen und CMYK-Profile.

> **Experimenteller Funktionsumfang.** Prüfe zuerst die [unterstützten Ein- und Ausgabeformate und ihre Grenzen](docs/compatibility.md). Schriften, Codepages und externe Ressourcen beeinflussen das Ergebnis. Vergleiche für Druck und Archivierung einen repräsentativen Auftrag mit einer verlässlichen Referenz.

## Welcher Einstieg passt?

| Aufgabe | Java und Kommandozeile | Browser |
| --- | --- | --- |
| Datenstrom lesen | [Rohdaten untersuchen](docs/field-inspection.md#choose-a-reading-policy) oder [Seiten zählen](docs/user-guide.md#count-pages-without-rendering) | [Von der Vorschau zu den Quelldaten springen](docs/field-inspection.md#follow-the-preview) |
| AFP-Generator prüfen | [Strikte Prüfung in den Build einbinden](docs/validator.md#run-in-a-build) | [Fehlerstelle und Normverweis finden](docs/validator.md#find-the-byte-in-the-browser) |
| Empfänger finden | [Logische Attribute lesen](docs/metadata-tags.md) oder [private NOPs auswerten](docs/nop-profiles.md) | [1.000 Seiten ausprobieren](https://carstenartur.github.io/afp/viewer.html?sample=meer), [Gruppen öffnen](docs/browser-rendering.md#navigate-a-print-job) oder [private Felder durchsuchen](docs/nop-profiles.md#search-private-nops-in-the-browser) |
| Text und Bilder darstellen | [Schriften und externe Ressourcen bereitstellen](docs/user-guide.md#supply-an-afp-resource-library) | [Lokale Ressourcen](docs/browser-rendering.md#external-afp-resources) oder [CMYK-Profil auswählen](docs/browser-rendering.md#cmyk-conversion-and-jvm-comparison) |
| Inhalte auslesen | [Text, Tabellen und Bilder in Docling importieren](tools/docling/README.md) | [Seitentext durchsuchen](docs/browser-rendering.md#search-page-text) |
| AFP schreiben (Entwicklungsstand) | [Nachdrucken, zusammenführen, schwärzen oder neu erzeugen](docs/native-afp.md) | [Seite oder Gruppe entnehmen](docs/native-afp.md#download-in-the-viewer) oder [Objekt zurückverfolgen](docs/field-inspection.md#trace-a-visible-object) |
| Java ImageIO nutzen | [AFP und IOCA lesen oder Rasterseiten schreiben](docs/imageio.md) | [Fiji-Plugin installieren und Beispiel vermessen](docs/imageio.md#imagej-and-fiji) |
| Migration prüfen | [Pixel, Text und Felder vergleichen](docs/production.md#compare-a-migration) | [Zwei Dateien lokal vergleichen](docs/compare-viewer.md) |
| Seriendruck erstellen | [PPML mit wiederverwendbaren Objekten schreiben](docs/ppml.md#write-a-reusable-object) und [Empfänger in PDF/VT übernehmen](docs/ppml.md#convert-a-job) | [JPEG- und PNG-Inhalte anzeigen](docs/ppml.md#open-a-local-job) und zwischen Dokumenten springen |
| Seiten nach einer Umstellung zuordnen | [AFP, PPML und PDF vergleichen](docs/ppml.md#align-pages-across-formats) | [Einzelne AFP-Seiten überlagern](docs/compare-viewer.md) |
| PDF oder PDF/A-2b erzeugen | [Auftrag konvertieren](docs/pdf.md#try-afp-to-pdf) oder [Empfänger trennen](docs/production.md#separate-recipients) | [Seitengruppe mit Lesezeichen speichern](docs/browser-rendering.md#local-pdf-download) |
| Bibliothek einbinden | [JAR einbinden](docs/user-guide.md#embed-the-library) und [Java-Beispiele ausführen](docs/cookbook.md) | [npm-Modul installieren](docs/npm.md) oder [große Seiten in Streifen rastern](docs/browser-rendering.md#raster-output) |

**Druckproduktion auf der JVM** · [PDF-Ausgabe vorab prüfen](docs/production.md#rehearse-pdf-output) · [Blattseiten und Barcodes prüfen](docs/production-sheets.md) · [PCL 5e erzeugen](docs/production.md#check-sheets-and-produce-pcl) · [PWG Raster vorbereiten und IPP-Versand prüfen](docs/production-ipp.md) · [PDF/X-4 oder PDF/VT-1 exportieren](docs/production-pdf.md) · [CMYK-Farbauszüge prüfen](docs/production-pdf.md#which-separations-survive)

## Die erste Seite rendern

Du benötigst Git, JDK 25 und Maven ab Version 3.9. Das [Java-Beispiel](examples/RenderAfp.java) erzeugt seine eigene Eingabe. Unter Linux und macOS genügen die folgenden Befehle. Die [PowerShell-Anleitung für Windows](docs/user-guide.md#run-the-sample) steht im Nutzerhandbuch.

```sh
git clone https://github.com/carstenartur/afp.git
cd afp
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java
```

Das Programm gibt den Pfad eines neuen Verzeichnisses und `Pages rendered = 1` aus. Öffne dort **`page-1.svg`**. Der Text „Hello, AFP!“ beginnt 36 Punkt vom linken Rand entfernt. Seine Grundlinie liegt 72 Punkt unter dem oberen Rand.

Für einen eigenständigen Druckauftrag hängst du den Dateipfad an den Java-Befehl an. Bei fehlenden Schriften oder unbekannten Objekten kann der Leser abbrechen, nachdem er bereits einzelne Seiten ausgegeben hat. Die [Fehlerdiagnose](docs/user-guide.md#troubleshooting) hilft bei der Eingrenzung.

## Welche Version brauche ich?

AFP, JavaPostScript und Document Core verwenden eine gemeinsame Versionsnummer. Das nächste Release ist für **0.1.1** vorgesehen. Entwicklungsstände tragen den Zusatz `-SNAPSHOT`. Die Downloadlinks verweisen auf veröffentlichte Pakete.

Der Schnellstart baut den ausgecheckten Quellstand. Galerie und Online-Dokumentation
folgen erfolgreichen Bereitstellungen aus `main`. Für reproduzierbare Ergebnisse wählst du
einen Tag oder hältst den Commit mit `git rev-parse HEAD` fest. [Versionen und Ausgabeziele vergleichen](docs/compatibility.md).

| Variante | Verwendung |
| --- | --- |
| Aktueller Quellstand | [PPML-Modul bauen und prüfen](docs/developer-guide.md#verify-the-ppml-module) oder [Browser-Paket lokal bauen](docs/npm.md#build-the-npm-archive). Die PPML-Konvertierung in ein RGB-Prüfbild erhält keine ursprünglichen CMYK-Auszüge. |
| [Java 0.1.0-alpha.3](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3) | Lade JAR, POM und Prüfsummen herunter. Binde die [Laufzeitabhängigkeiten mit Maven](docs/user-guide.md#embed-the-library) ein. |
| [Browser-Paket auf npm](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3) | [Die erste Seite in HTML anzeigen](tools/teavm/npm/README.md#display-the-first-page) oder [TypeScript verwenden](docs/npm.md#use-typescript). |
| [Quellstand der dritten Alpha](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.3) | [Neuerungen nachlesen](docs/releases/0.1.0-alpha.3.md) oder [das npm-Archiv bauen und testen](docs/npm.md#build-the-npm-archive). |

Für deine Webanwendung installierst du die geprüfte Version und speicherst die Datei `package-lock.json` im Projekt.

```sh
npm install --save-exact --ignore-scripts @carstenhammer/afp@0.1.0-alpha.3
```

Das **npm-Modul** enthält die Browser-API und den Worker. Der [vollständige Viewer](docs/browser-rendering.md#build-the-viewer) ergänzt die Bedienoberfläche für Navigation, Feldanzeige und Dateivergleich. Die [Installationsanleitung](docs/npm.md#install-from-npm) zeigt, wie du die aktuellen Tags `latest` und `alpha` prüfst und das Paket offline installierst.

Die Entwicklungsstände von AFP und [JavaPostScript](https://github.com/carstenartur/JavaPostScript) beziehen [Document Core](docs/document-core.md#building-the-consumers) über die [BOM 0.1.0 von Maven Central](https://central.sonatype.com/artifact/io.github.carstenartur/document-bom/0.1.0). Verwende ältere JARs mit eingebetteten Klassen in getrennten Installationen.

## Was ist geprüft?

- Der [PPML-Test](docs/ppml.md#reproduce-the-checks) prüft Empfängergrenzen und die gemeinsame Nutzung von Grafiken. Für zwei Testseiten vergleicht er alle 207.360 Pixel mit einer unabhängig erzeugten Vorlage.
- Der [Vergleich mit externen AFP-Dateien](docs/rafptor-comparison.md) umfasst 20 geprüfte Eingaben, 404 strukturierte Felder und drei Dokumentseiten. Er unterscheidet die bytegenaue Wiedergabe der Daten von der Ressourcenprüfung und der Seitendarstellung.
- Der [Bildvergleich](docs/visual-fidelity.md) prüft 528.832 Pixel aus sechs externen Ressourcen und vergleicht generierte AFP-Seiten mit separat gerasterten PDF-Referenzen.
- Die [Farbtests](docs/browser-rendering.md#manual-icc-regression-on-macos) vergleichen zwei CMYK-Profile in Chromium, Firefox und Safari mit Java. Gemessen wird die digitale Ausgabe vor der Kalibrierung eines Ausgabegeräts.
- Beim [Vergleich der CMYK-Farbauszüge](tools/press-check/plates.md) blieben alle dekodierten Farbwerte in vier Exporten von `bim.afp` erhalten. [pdf0 und pypdf](docs/production-pdf.md#check-the-finished-file) prüfen einen Teil der Anforderungen an PDF/X-4 und PDF/VT-1. Lass die Druckerei die Produktionsdatei prüfen und einen Proof erstellen.
- Die [Messungen mit 600 dpi](docs/raster-600.md) dokumentieren Speicherbedarf und Pixelvergleiche für ausgewählte Druckaufträge. Die [Architektur](docs/architecture.md) erklärt, welche Daten über Seitengrenzen hinweg im Speicher bleiben.

## Schlagworte

- **Druckdaten** · Advanced Function Presentation (AFP), MO:DCA, PTOCA, PPML, variabler Datendruck
- **Ausgabe** · PDF, PDF/A, PDF/X und PDF/VT (experimentell), SVG, PCL
- **Technik** · Java, Java2D, ICC, OpenType, TeaVM, WebAssembly

<a id="entstehung-lizenz-und-zitation"></a>

## Entstehung

AFP für Java ist eine eigenständige, **mit KI-Unterstützung entwickelte Implementierung** auf Grundlage öffentlich zugänglicher AFP- und PPML-Spezifikationen. Der [Herkunftsnachweis](docs/provenance.md) erläutert das Clean-Room-Verfahren, die Quellen und die Grenzen der Vergleichstests.

## Lizenz

Die [MIT-Lizenz](LICENSE) erlaubt es, den eigenen Projektcode auch kommerziell zu nutzen, zu ändern und weiterzugeben. Füge Kopien und wesentlichen Teilen der Software den Urheberrechts- und Erlaubnisvermerk bei. Die Software wird ohne Gewähr bereitgestellt.

Für Abhängigkeiten, Schriften, Profile und Eingabedateien gelten eigene Bedingungen. Veröffentliche keine Kundendokumente in Issues. [Mitwirken](CONTRIBUTING.md) · [Sicherheitslücke vertraulich melden](SECURITY.md)

## Zitation

Zitiere Carsten Hammer, *AFP for Java*, [DOI 10.5281/zenodo.25653171](https://doi.org/10.5281/zenodo.25653171). Gib zusätzlich den verwendeten Tag oder Commit an. [Zitierdaten](CITATION.cff)
