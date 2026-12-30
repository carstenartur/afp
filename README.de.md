# AFP für Java

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![Browser preview](https://github.com/carstenartur/afp/actions/workflows/browser.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/browser.yml)
[![Apache FOP](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![npm](https://img.shields.io/npm/v/%40carstenhammer%2Fafp?logo=npm&label=npm)](https://www.npmjs.com/package/@carstenhammer/afp)
[![MIT](https://img.shields.io/badge/license-MIT-147369.svg)](LICENSE)
[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25653171.svg)](https://doi.org/10.5281/zenodo.25653171)

Mit AFP für Java liest du Druckdaten im Format **Advanced Function Presentation (AFP)**, untersuchst einzelne Datenfelder und gibst Seiten als SVG, mit Java2D oder als PDF aus. Java liefert jede Seite, sobald sie verarbeitet ist. Im Browser kannst du ohne Java-Installation direkt zu einer Seite springen.

**[Galerie öffnen](https://carstenartur.github.io/afp/)** · [Schnellstart](#die-erste-seite-rendern) · [Dokumentation](docs/README.md) · [Versionshinweise](docs/releases/0.1.0-alpha.3.md) · [English](README.md)

| Fahrkarte · 2 Seiten | Programm · 1 Seite | Messreihe · 1.000 Seiten |
| :--- | :--- | :--- |
| [![Grüne Hügellandschaft](https://carstenartur.github.io/afp/samples/reise.png)](https://carstenartur.github.io/afp/samples/reise.afp) | [![Stadt im Abendlicht](https://carstenartur.github.io/afp/samples/stadt.png)](https://carstenartur.github.io/afp/samples/stadt.afp) | [![Sonnenuntergang am Meer](https://carstenartur.github.io/afp/samples/meer.png)](https://carstenartur.github.io/afp/samples/meer.afp) |
| Hin- und Rückfahrt vergleichen | Bild und Text prüfen | Direkt zu Seite 1.000 springen |

In der [Galerie](https://carstenartur.github.io/afp/) kannst du alle drei Beispiele ausprobieren. Ein Klick auf ein Vorschaubild lädt die zugehörige AFP-Datei herunter. Der [Viewer mit Ressourceneinstellungen](https://carstenartur.github.io/afp/viewer.html) öffnet auch eigene Dokumente mit externen Ressourcen und einem CMYK-Profil. Die Verarbeitung erfolgt im Browser.

> **Experimenteller Funktionsumfang.** Prüfe zuerst die [Kompatibilität](docs/user-guide.md#compatibility). Schriften, Codepages und externe Ressourcen beeinflussen das Ergebnis. Vergleiche für Druck und Archivierung einen repräsentativen Auftrag mit einer verlässlichen Referenz.

## Welcher Einstieg passt?

| Aufgabe | Einstieg |
| --- | --- |
| Datenfelder untersuchen oder erhalten | [StructuredField](src/main/java/io/github/carstenartur/afp/StructuredField.java) liest und schreibt Kennungen, Flags und Nutzdaten auch bei unbekannten Feldern. |
| Seiten zählen oder die Verschachtelung prüfen | [AfpParser](src/main/java/io/github/carstenartur/afp/AfpParser.java) meldet die Dokumentstruktur an einen Listener. Die Seiten müssen dafür nicht gerendert werden. |
| Im Druckauftrag navigieren | [1.000 Seiten in zehn Gruppen ausprobieren](https://carstenartur.github.io/afp/viewer.html?sample=meer) oder nach dem Öffnen einer eigenen Datei [Contents](docs/browser-rendering.md#navigate-a-print-job) wählen. |
| Einen Abschnitt finden und exportieren | [Seitentext durchsuchen](docs/browser-rendering.md#search-page-text), [die zugehörigen Felder anzeigen](docs/field-inspection.md#follow-the-preview) oder [eine Gruppe mit PDF-Lesezeichen speichern](docs/browser-rendering.md#local-pdf-download). Für private Felder lässt sich ein [lokales NOP-Profil](docs/nop-profiles.md#search-private-nops-in-the-browser) auswählen. |
| Eine Migration prüfen | [Zwei lokale Dateien vergleichen](docs/compare-viewer.md), Unterschiede im Bild markieren und Text oder Datenfelder separat prüfen. |
| Druckaufträge vorbereiten | [Ausgabe prüfen, Empfänger trennen oder PCL erzeugen](docs/production.md). Siehe auch [Blattplanung und Barcodes](docs/production-sheets.md), [PWG Raster und IPP](docs/production-ipp.md) sowie [experimentelles PDF/X-4 und PDF/VT-1](docs/production-pdf.md). |
| Einen AFP-Generator prüfen | [Druckdatei im Viewer oder im Build prüfen](docs/validator.md), zum betroffenen Byte springen, die Normstelle öffnen und den Prüfbericht als JSON speichern. |
| Druckdaten untersuchen oder Metadaten exportieren | [Felder lokal untersuchen](docs/field-inspection.md), logische Attribute lesen und firmenspezifische NOPs mit einem eigenen Profil auswerten. |
| Seiten darstellen oder Text und Grafik untersuchen | [AfpPageReader](src/main/java/io/github/carstenartur/afp/AfpPageReader.java) ermittelt Seitengröße, Text, Pfade und Bilder. Für Verweise im Druckauftrag kannst du [externe Ressourcen bereitstellen](docs/user-guide.md#supply-an-afp-resource-library). |
| AFP in PDF umwandeln | Das [ausführbare PDF-Beispiel](docs/pdf.md#try-afp-to-pdf) prüft mit Poppler, ob der Text durchsuchbar ist. Für [PDF/A-2b](docs/pdf.md#export-on-the-jvm) gelten zusätzliche Anforderungen. |
| Text, Tabellen und Bilder extrahieren | Der lokale [Docling-Adapter](tools/docling/README.md) kann Text nach Zeilen oder Spalten ordnen, Tabellen erkennen und Bilder einbetten. |
| Einen Viewer integrieren oder große Seiten drucken | Die [Browser-API](docs/browser-rendering.md) unterstützt JavaScript und WebAssembly GC sowie die [streifenweise Rasterausgabe](docs/browser-rendering.md#raster-output). |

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

| Variante | Verwendung |
| --- | --- |
| [Java-Vorabversion 0.1.0-alpha.2](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.2) | Für reproduzierbare Builds den [markierten Quellstand](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.2) in einem eigenen Arbeitsverzeichnis auschecken und [lokal mit Maven einbinden](https://github.com/carstenartur/afp/blob/v0.1.0-alpha.2/docs/user-guide.md#embed-the-library). |
| [Browser-Paket auf npm](https://www.npmjs.com/package/@carstenhammer/afp) | `npm install @carstenhammer/afp@0.1.0-alpha.2` · [API dieser Version](https://github.com/carstenartur/afp/blob/v0.1.0-alpha.2/tools/teavm/npm/README.md) |
| [Quellversion 0.1.0-alpha.3](docs/releases/0.1.0-alpha.3.md) | Dieser Stand enthält das ICC-Farbmanagement im Browser, das Lesen einzelner Bildobjekte, die Codepage-Zuordnung je Schrift im PDF-Beispiel und den Docling-Adapter. Halte neben der Maven-Version auch den Git-Commit fest. |

Die Galerie folgt den erfolgreichen Veröffentlichungen aus `main`. Ihr Funktionsumfang kann vom npm-Paket abweichen. Wenn du AFP und [JavaPostScript](https://github.com/carstenartur/JavaPostScript) zusammen nutzt, baue den [gemeinsamen Dokumentenkern](document-core/README.md#building-the-consumers) einmal für beide Bibliotheken. Das eigenständige AFP-Paket enthält ihn bereits.

## Was ist geprüft?

- Der [Vergleich mit externen AFP-Dateien](docs/rafptor-comparison.md) umfasst 20 geprüfte Eingaben, 404 strukturierte Felder und drei Dokumentseiten. Er unterscheidet die bytegenaue Wiedergabe der Daten von der Ressourcenprüfung und der Seitendarstellung.
- Der [Bildvergleich](docs/visual-fidelity.md) prüft 528.832 Pixel aus sechs externen Ressourcen und vergleicht generierte AFP-Seiten mit separat gerasterten PDF-Referenzen.
- Die [Farbtests](docs/browser-rendering.md#manual-icc-regression-on-macos) vergleichen zwei CMYK-Profile in Chromium, Firefox und Safari mit Java. Gemessen wird die digitale Ausgabe vor der Kalibrierung eines Ausgabegeräts.
- Die [Messungen mit 600 dpi](docs/raster-600.md) dokumentieren Speicherbedarf und Pixelvergleiche für ausgewählte Druckaufträge. Die [Architektur](docs/architecture.md) erklärt, welche Daten über Seitengrenzen hinweg im Speicher bleiben.

## Entstehung, Lizenz und Zitation

AFP für Java ist eine eigenständige, **mit KI-Unterstützung entwickelte Implementierung** auf Grundlage öffentlich zugänglicher AFP-Spezifikationen. Der [Herkunftsnachweis](docs/provenance.md) erläutert das Clean-Room-Verfahren, die Quellen und die Grenzen der Vergleichstests.

Der eigene Quellcode steht unter der [MIT-Lizenz](LICENSE). Für Abhängigkeiten, Schriften, Profile und Eingabedateien gelten eigene Bedingungen. Veröffentliche keine Kundendokumente in Issues. [Mitwirken](CONTRIBUTING.md) · [Sicherheitslücke vertraulich melden](SECURITY.md)

Zitiere Carsten Hammer, *AFP for Java*, [DOI 10.5281/zenodo.25653171](https://doi.org/10.5281/zenodo.25653171). Gib zusätzlich den verwendeten Tag oder Commit an. [Zitierdaten](CITATION.cff)
