# AFP for Java

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![Browser preview](https://github.com/carstenartur/afp/actions/workflows/browser.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/browser.yml)
[![Apache FOP](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![npm](https://img.shields.io/npm/v/%40carstenhammer%2Fafp?logo=npm&label=npm)](https://www.npmjs.com/package/@carstenhammer/afp)
[![MIT](https://img.shields.io/badge/license-MIT-147369.svg)](LICENSE)
[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25653171.svg)](https://doi.org/10.5281/zenodo.25653171)

Read **Advanced Function Presentation (AFP)** print streams in Java, inspect individual records, or render pages to SVG, Java2D and PDF. The Java reader delivers each page as it is ready. The browser viewer lets you jump to a page without installing Java.

**[Open the gallery](https://carstenartur.github.io/afp/)** · [Quick start](#render-your-first-page) · [Documentation](docs/README.md) · [Release notes](docs/releases/0.1.0-alpha.3.md) · [Deutsch](README.de.md)

| Train ticket · 2 pages | Museum programme · 1 page | Weather log · 1,000 pages |
| :--- | :--- | :--- |
| [![Rolling green hills](https://carstenartur.github.io/afp/samples/reise.png)](https://carstenartur.github.io/afp/samples/reise.afp) | [![City skyline at dusk](https://carstenartur.github.io/afp/samples/stadt.png)](https://carstenartur.github.io/afp/samples/stadt.afp) | [![Sunset over the sea](https://carstenartur.github.io/afp/samples/meer.png)](https://carstenartur.github.io/afp/samples/meer.afp) |
| Compare both journeys | Inspect image and text placement | Jump directly to page 1,000 |

Open the [gallery](https://carstenartur.github.io/afp/) to try the three generated jobs, or select a thumbnail to download the corresponding AFP file. The [viewer with resource settings](https://carstenartur.github.io/afp/viewer.html) accepts your own document, external resources and a CMYK profile. Files are processed in the browser.

> **Experimental support.** Check [compatibility](docs/user-guide.md#compatibility) before processing a new document family. Fonts, code pages and external resources can change the result. For print and archival work, compare a representative job with a trusted reference.

## Choose a starting point

| Task | Start here |
| --- | --- |
| Inspect or preserve raw fields | [StructuredField](src/main/java/io/github/carstenartur/afp/StructuredField.java) reads and writes identifiers, flags and bodies, including unknown fields. |
| Count pages or validate nesting | [AfpParser](src/main/java/io/github/carstenartur/afp/AfpParser.java) sends events to a listener without rendering. |
| Navigate a print job | [Try 1,000 pages in ten groups](https://carstenartur.github.io/afp/viewer.html?sample=meer) or choose [Contents](docs/browser-rendering.md#navigate-a-print-job) after opening your file. |
| Find and export a section | [Search page text](docs/browser-rendering.md#search-page-text), [inspect the source fields](docs/field-inspection.md#follow-the-preview) or [save a group with PDF bookmarks](docs/browser-rendering.md#local-pdf-download). |
| Check a migration | [Compare two local files](docs/compare-viewer.md) with a difference mask, split view and independent text and field checks. |
| Prepare a print job | [Rehearse output, split recipients or write PCL](docs/production.md). Review [sheet fronts and backs](docs/production-sheets.md), [PWG Raster and IPP](docs/production-ipp.md) or [experimental PDF/X-4 and PDF/VT-1](docs/production-pdf.md). |
| Check an AFP writer | [Validate a print file](docs/validator.md) in the viewer or in a build. Jump to the offending byte, follow the specification reference or save a JSON report. |
| Inspect a print stream or export metadata | [Inspect fields locally](docs/field-inspection.md), read logical tags and decode private NOPs with an explicit profile. |
| Render pages or inspect text and graphics | [AfpPageReader](src/main/java/io/github/carstenartur/afp/AfpPageReader.java) resolves page geometry, text, paths and images. [Supply resources](docs/user-guide.md#supply-an-afp-resource-library) for jobs that refer to external objects. |
| Convert a job to PDF | [Run the PDF example](docs/pdf.md#try-afp-to-pdf) and check a searchable page with Poppler. See the [PDF/A-2b requirements](docs/pdf.md#export-on-the-jvm) for archival output. |
| Extract text, tables and pictures | [Import into Docling](tools/docling/README.md) locally. Choose source, row or column order. Table detection and image embedding are optional. |
| Embed a viewer or print large pages | [Browser API](docs/browser-rendering.md) for JavaScript and WebAssembly GC, including [raster bands](docs/browser-rendering.md#raster-output). |

## Render your first page

Use Git, JDK 25 and Maven 3.9 or newer. The [example](examples/RenderAfp.java) generates its own input. On Linux or macOS run the following in a shell. [Windows instructions](docs/user-guide.md#run-the-sample) are in the user guide.

```sh
git clone https://github.com/carstenartur/afp.git
cd afp
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java
```

The program prints a new directory and `Pages rendered = 1`. Open **`page-1.svg`** there to see “Hello, AFP!” at 36 points from the left and a baseline 72 points from the top.

For a self-contained print stream, append its path to the Java command. The reader reports missing fonts and unsupported objects. A later page can fail after earlier SVGs have been written. [Troubleshooting](docs/user-guide.md#troubleshooting) covers common causes.

## Select a version

| Distribution | How to use it |
| --- | --- |
| [Java prerelease 0.1.0-alpha.2](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.2) | Check out the tag in a fresh clone and use [Maven locally](https://github.com/carstenartur/afp/blob/v0.1.0-alpha.2/docs/user-guide.md#embed-the-library). Use the [tagged source](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.2) for reproducible builds. |
| [npm browser package](https://www.npmjs.com/package/@carstenhammer/afp) | `npm install @carstenhammer/afp@0.1.0-alpha.2` · [API for that version](https://github.com/carstenartur/afp/blob/v0.1.0-alpha.2/tools/teavm/npm/README.md) |
| [Source build 0.1.0-alpha.3](docs/releases/0.1.0-alpha.3.md) | Build this checkout for browser ICC conversion, standalone image decoding, named font mappings in the PDF example and Docling. Record the Git revision alongside the Maven version. |

The browser gallery follows successful deployments from `main`. Its features can differ from the npm package. For AFP and [JavaPostScript](https://github.com/carstenartur/JavaPostScript) in one application, build the [shared Document Core](document-core/README.md#building-the-consumers) once. A standalone AFP build already includes it.

## What we verify

- [External AFP comparison](docs/rafptor-comparison.md) covers 20 verified inputs, 404 structured fields and three source pages. It distinguishes field preservation, resource checks and rendering.
- [Visual comparisons](docs/visual-fidelity.md) check 528,832 pixels in six external resources and compare generated AFP pages with independently rasterized PDFs.
- [Browser colour tests](docs/browser-rendering.md#manual-icc-regression-on-macos) compare two CMYK profiles against Java in Chromium, Firefox and Safari. They measure digital output before device calibration.
- [600 dpi measurements](docs/raster-600.md) report memory use and pixel comparisons for specific jobs. [Architecture](docs/architecture.md) explains what remains in memory between pages.

## Origin, license and citation

This is an independent **AI-assisted implementation** based on public AFP specifications. The [provenance record](docs/provenance.md) describes the clean-room approach, references, interoperability work and limits of validation.

Original code is [MIT licensed](LICENSE). Dependencies, fonts, profiles and input documents retain their own terms. Keep customer documents out of public issues. [Contribute](CONTRIBUTING.md) · [Report a vulnerability privately](SECURITY.md)

Cite Carsten Hammer, *AFP for Java*, [DOI 10.5281/zenodo.25653171](https://doi.org/10.5281/zenodo.25653171). Include the tag or commit you used. [Citation metadata](CITATION.cff)
