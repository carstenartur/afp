# AFP für Java

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![Browser preview](https://github.com/carstenartur/afp/actions/workflows/browser.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/browser.yml)
[![Apache FOP](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![npm](https://img.shields.io/npm/v/%40carstenhammer%2Fafp?logo=npm&label=npm)](https://www.npmjs.com/package/@carstenhammer/afp)
[![MIT](https://img.shields.io/badge/license-MIT-147369.svg)](LICENSE)
[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25653171.svg)](https://doi.org/10.5281/zenodo.25653171)

Mit AFP für Java liest du Druckdaten im Format **Advanced Function Presentation (AFP)**, untersuchst einzelne Datenfelder und gibst Seiten als SVG, mit Java2D oder als PDF aus. Java liefert jede Seite, sobald sie verarbeitet ist. Im Viewer kannst du ohne Java-Installation lokale Aufträge durchsuchen und vergleichen. Für deine eigene Webanwendung gibt es ein [Beispiel mit npm](docs/npm.md#show-one-page).

**[Galerie öffnen](https://carstenartur.github.io/afp/)** · [Schnellstart](#die-erste-seite-rendern) · [Dokumentation](https://carstenartur.github.io/afp/docs/) · [Anleitungen im Quellbaum](docs/README.md) · [npm](docs/npm.md) · [Versionen](#welche-version-brauche-ich) · [English](README.md)

| Fahrkarte · 2 Seiten | Programm · 1 Seite | Messreihe · 1.000 Seiten |
| :--- | :--- | :--- |
| [![Grüne Hügellandschaft](https://carstenartur.github.io/afp/samples/reise.png)](https://carstenartur.github.io/afp/samples/reise.afp) | [![Stadt im Abendlicht](https://carstenartur.github.io/afp/samples/stadt.png)](https://carstenartur.github.io/afp/samples/stadt.afp) | [![Sonnenuntergang am Meer](https://carstenartur.github.io/afp/samples/meer.png)](https://carstenartur.github.io/afp/samples/meer.afp) |
| Hin- und Rückfahrt vergleichen | Bild und Text prüfen | Direkt zu Seite 1.000 springen |

In der [Galerie](https://carstenartur.github.io/afp/) kannst du alle drei Beispiele ausprobieren. Ein Klick auf ein Vorschaubild lädt die zugehörige AFP-Datei herunter. Der [Viewer mit Ressourceneinstellungen](https://carstenartur.github.io/afp/viewer.html) öffnet auch eigene Dokumente mit externen Ressourcen und einem CMYK-Profil. Die Verarbeitung erfolgt im Browser.

> **Experimenteller Funktionsumfang.** Prüfe zuerst die [unterstützten Ein- und Ausgabeformate und ihre Grenzen](docs/compatibility.md). Schriften, Codepages und externe Ressourcen beeinflussen das Ergebnis. Vergleiche für Druck und Archivierung einen repräsentativen Auftrag mit einer verlässlichen Referenz.

## Welcher Einstieg passt?

| Aufgabe | Java und Kommandozeile | Browser |
| --- | --- | --- |
| Datenstrom lesen | [Rohdaten untersuchen](docs/field-inspection.md#choose-a-reading-policy) oder [Seiten zählen](docs/user-guide.md#count-pages-without-rendering) | [Von der Vorschau zu den Quelldaten springen](docs/field-inspection.md#follow-the-preview) |
| AFP-Generator prüfen | [Strikte Prüfung in den Build einbinden](docs/validator.md#run-in-a-build) | [Fehlerstelle und Normverweis finden](docs/validator.md#find-the-byte-in-the-browser) |
| Empfänger finden | [Logische Attribute lesen](docs/metadata-tags.md) oder [private NOPs auswerten](docs/nop-profiles.md) | [1.000 Seiten ausprobieren](https://carstenartur.github.io/afp/viewer.html?sample=meer), [Gruppen öffnen](docs/browser-rendering.md#navigate-a-print-job) oder [private Felder durchsuchen](docs/nop-profiles.md#search-private-nops-in-the-browser) |
| Text und Bilder darstellen | [Schriften und externe Ressourcen bereitstellen](docs/user-guide.md#supply-an-afp-resource-library) | [Lokale Ressourcen](docs/browser-rendering.md#external-afp-resources) oder [CMYK-Profil auswählen](docs/browser-rendering.md#cmyk-conversion-and-jvm-comparison) |
| Inhalte auslesen | [Text, Tabellen und Bilder in Docling importieren](tools/docling/README.md) | [Seitentext durchsuchen](docs/browser-rendering.md#search-page-text) |
| Migration prüfen | [Pixel, Text und Felder vergleichen](docs/production.md#compare-a-migration) | [Zwei Dateien lokal vergleichen](docs/compare-viewer.md) |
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

**PPML im Entwicklungsstand** · [Druckaufträge prüfen, konvertieren und vergleichen](docs/ppml.md). Das optionale Java-Modul nutzt denselben Dokumentenkern wie AFP und JavaPostScript.

## Welche Version brauche ich?

Der Schnellstart baut den ausgecheckten Quellstand. Galerie und Online-Dokumentation
folgen erfolgreichen Bereitstellungen aus `main`. Für reproduzierbare Ergebnisse wählst du
einen Tag oder hältst den Commit mit `git rev-parse HEAD` fest. [Versionen und Ausgabeziele vergleichen](docs/compatibility.md).

| Variante | Verwendung |
| --- | --- |
| [Java 0.1.0-alpha.3](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3) | Lade JAR, POM und Prüfsummen herunter. Binde die [Laufzeitabhängigkeiten mit Maven](docs/user-guide.md#embed-the-library) ein. |
| [Browser-Paket auf npm](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3) | [Die erste Seite in HTML anzeigen](tools/teavm/npm/README.md#display-the-first-page) oder [TypeScript verwenden](docs/npm.md#use-typescript). |
| [Quellstand der dritten Alpha](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.3) | [Neuerungen nachlesen](docs/releases/0.1.0-alpha.3.md) oder [das npm-Archiv bauen und testen](docs/npm.md#build-the-npm-archive). |

Für deine Webanwendung installierst du die geprüfte Version und speicherst die Datei `package-lock.json` im Projekt.

```sh
npm install --save-exact --ignore-scripts @carstenhammer/afp@0.1.0-alpha.3
```

Das **npm-Modul** enthält die Browser-API und den Worker. Der [vollständige Viewer](docs/browser-rendering.md#build-the-viewer) ergänzt die Bedienoberfläche für Navigation, Feldanzeige und Dateivergleich. Die [Installationsanleitung](docs/npm.md#install-from-npm) zeigt, wie du die aktuellen Tags `latest` und `alpha` prüfst und das Paket offline installierst.

Wenn du AFP und [JavaPostScript](https://github.com/carstenartur/JavaPostScript) zusammen nutzt, baue den [gemeinsamen Dokumentenkern](document-core/README.md#building-the-consumers) einmal für beide Bibliotheken. Das eigenständige AFP-Paket enthält ihn bereits.

## Was ist geprüft?

- Der [Vergleich mit externen AFP-Dateien](docs/rafptor-comparison.md) umfasst 20 geprüfte Eingaben, 404 strukturierte Felder und drei Dokumentseiten. Er unterscheidet die bytegenaue Wiedergabe der Daten von der Ressourcenprüfung und der Seitendarstellung.
- Der [Bildvergleich](docs/visual-fidelity.md) prüft 528.832 Pixel aus sechs externen Ressourcen und vergleicht generierte AFP-Seiten mit separat gerasterten PDF-Referenzen.
- Die [Farbtests](docs/browser-rendering.md#manual-icc-regression-on-macos) vergleichen zwei CMYK-Profile in Chromium, Firefox und Safari mit Java. Gemessen wird die digitale Ausgabe vor der Kalibrierung eines Ausgabegeräts.
- Beim [Vergleich der CMYK-Farbauszüge](tools/press-check/plates.md) blieben alle dekodierten Farbwerte in vier Exporten von `bim.afp` erhalten. [pdf0 und pypdf](docs/production-pdf.md#check-the-finished-file) prüfen einen Teil der Anforderungen an PDF/X-4 und PDF/VT-1. Lass die Druckerei die Produktionsdatei prüfen und einen Proof erstellen.
- Die [Messungen mit 600 dpi](docs/raster-600.md) dokumentieren Speicherbedarf und Pixelvergleiche für ausgewählte Druckaufträge. Die [Architektur](docs/architecture.md) erklärt, welche Daten über Seitengrenzen hinweg im Speicher bleiben.

## Entstehung, Lizenz und Zitation

AFP für Java ist eine eigenständige, **mit KI-Unterstützung entwickelte Implementierung** auf Grundlage öffentlich zugänglicher AFP-Spezifikationen. Der [Herkunftsnachweis](docs/provenance.md) erläutert das Clean-Room-Verfahren, die Quellen und die Grenzen der Vergleichstests.

Der eigene Quellcode steht unter der [MIT-Lizenz](LICENSE). Für Abhängigkeiten, Schriften, Profile und Eingabedateien gelten eigene Bedingungen. Veröffentliche keine Kundendokumente in Issues. [Mitwirken](CONTRIBUTING.md) · [Sicherheitslücke vertraulich melden](SECURITY.md)

Zitiere Carsten Hammer, *AFP for Java*, [DOI 10.5281/zenodo.25653171](https://doi.org/10.5281/zenodo.25653171). Gib zusätzlich den verwendeten Tag oder Commit an. [Zitierdaten](CITATION.cff)
