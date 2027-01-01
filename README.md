# AFP for Java

**Process AFP and PPML print jobs in Java 25 and in the browser**

Validate AFP streams, compare print jobs and export pages to PDF or SVG.
The browser viewer opens local files without a Java installation.
For PostScript and EPS, use [JavaPostScript](https://github.com/carstenartur/JavaPostScript).
Both projects use the [Document Core](https://github.com/carstenartur/document-core) page model.

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![Browser preview](https://github.com/carstenartur/afp/actions/workflows/browser.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/browser.yml)
[![Apache FOP](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![npm](https://img.shields.io/npm/v/%40carstenhammer%2Fafp?logo=npm&label=npm)](https://www.npmjs.com/package/@carstenhammer/afp)
[![MIT](https://img.shields.io/badge/license-MIT-147369.svg)](LICENSE)
[![DOI](https://zenodo.org/badge/DOI/10.5281/zenodo.25653171.svg)](https://doi.org/10.5281/zenodo.25653171)

Read and validate **Advanced Function Presentation (AFP)** print streams, compare jobs and export PDFs. The Java reader delivers each page as it becomes available. In the browser, search local files and trace a diagnostic to the original field without installing Java.

For **variable data printing**, the current checkout also [reads and writes PPML jobs](docs/ppml.md). The [live PPML example](https://carstenartur.github.io/afp/?sample=muster) shows how two recipients share the same artwork. The published `0.1.0-alpha.3` packages on GitHub and npm predate PPML support.

**[Open the gallery](https://carstenartur.github.io/afp/)** · [License](#license) · [Formats](docs/compatibility.md#formats-at-a-glance) · [Quick start](#render-your-first-page) · [Documentation](https://carstenartur.github.io/afp/docs/) · [Guides in this checkout](docs/README.md) · [npm](docs/npm.md) · [Versions](#select-a-version) · [Deutsch](README.de.md)

| [Train ticket](https://carstenartur.github.io/afp/?sample=reise) | [Museum programme](https://carstenartur.github.io/afp/?sample=stadt) | [Weather log](https://carstenartur.github.io/afp/?sample=meer) | [Variable print](https://carstenartur.github.io/afp/?sample=muster) |
| :--- | :--- | :--- | :--- |
| [![Rolling green hills](https://carstenartur.github.io/afp/samples/reise.png)](https://carstenartur.github.io/afp/samples/reise.afp) | [![City skyline at dusk](https://carstenartur.github.io/afp/samples/stadt.png)](https://carstenartur.github.io/afp/samples/stadt.afp) | [![Sunset over the sea](https://carstenartur.github.io/afp/samples/meer.png)](https://carstenartur.github.io/afp/samples/meer.afp) | [![Concentric circles on teal](https://carstenartur.github.io/afp/samples/muster.png)](https://carstenartur.github.io/afp/samples/muster.zip) |
| AFP · 2 pages | AFP · 1 page | AFP · 1,000 pages | PPML · 2 recipients |

Select a title to try a sample or its image to download the file. In the PPML sample, choose **Dokument 2** to jump to page 3. Use the [full viewer](https://carstenartur.github.io/afp/viewer.html) for external AFP resources and CMYK profiles.

> **Experimental support.** Check [supported inputs, outputs and limits](docs/compatibility.md) before processing a new document family. Fonts, code pages and external resources can change the result. For print and archival work, compare a representative job with a trusted reference.

## Choose a starting point

| Task | Java and command line | Browser |
| --- | --- | --- |
| Read a stream | [Inspect raw fields](docs/field-inspection.md#choose-a-reading-policy) or [count pages](docs/user-guide.md#count-pages-without-rendering) | [Follow the preview to the original bytes](docs/field-inspection.md#follow-the-preview) |
| Check an AFP writer | [Run strict checks in a build](docs/validator.md#run-in-a-build) | [Find the byte and specification reference](docs/validator.md#find-the-byte-in-the-browser) |
| Find a recipient | [Read logical tags](docs/metadata-tags.md) or [decode private NOPs](docs/nop-profiles.md) | [Explore 1,000 pages](https://carstenartur.github.io/afp/viewer.html?sample=meer), [navigate groups](docs/browser-rendering.md#navigate-a-print-job) or [search private fields](docs/nop-profiles.md#search-private-nops-in-the-browser) |
| Resolve text and images | [Supply fonts and external resources](docs/user-guide.md#supply-an-afp-resource-library) | [Add local resources](docs/browser-rendering.md#external-afp-resources) or [a CMYK profile](docs/browser-rendering.md#cmyk-conversion-and-jvm-comparison) |
| Extract content | [Import text, tables and pictures into Docling](tools/docling/README.md) | [Search decoded page text](docs/browser-rendering.md#search-page-text) |
| Write AFP (development build) | [Reprint, merge, mask or create a job](docs/native-afp.md) | [Extract a page or group](docs/native-afp.md#download-in-the-viewer) or [trace an object](docs/field-inspection.md#trace-a-visible-object) |
| Use Java ImageIO | [Read AFP and IOCA or write raster jobs](docs/imageio.md) | [Install the Fiji plugin and measure a sample](docs/imageio.md#imagej-and-fiji) |
| Compare a migration | [Check pixels, text and fields](docs/production.md#compare-a-migration) | [Compare two local files](docs/compare-viewer.md) |
| Compose a variable job | [Write reusable PPML objects](docs/ppml.md#write-a-reusable-object) and [carry recipients into PDF/VT](docs/ppml.md#convert-a-job) | [Preview PNG and JPEG artwork](docs/ppml.md#open-a-local-job) and jump between documents |
| Align pages after conversion | [Compare AFP, PPML and PDF](docs/ppml.md#align-pages-across-formats) | [Overlay AFP page pairs](docs/compare-viewer.md) |
| Save PDF or PDF/A-2b | [Convert a job](docs/pdf.md#try-afp-to-pdf) or [split recipients](docs/production.md#separate-recipients) | [Save a page group with bookmarks](docs/browser-rendering.md#local-pdf-download) |
| Integrate the renderer | [Embed the JAR](docs/user-guide.md#embed-the-library) and [try the Java recipes](docs/cookbook.md) | [Install the npm module](docs/npm.md) or [render large pages in bands](docs/browser-rendering.md#raster-output) |

**Print production on the JVM** · [Rehearse PDF output](docs/production.md#rehearse-pdf-output) · [Inspect sheets and barcodes](docs/production-sheets.md) · [Write PCL 5e](docs/production.md#check-sheets-and-produce-pcl) · [Stage PWG Raster and review IPP delivery](docs/production-ipp.md) · [Export PDF/X-4 or PDF/VT-1](docs/production-pdf.md) · [Check CMYK separations](docs/production-pdf.md#which-separations-survive)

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

AFP, JavaPostScript and Document Core share the same release number. The next target is **0.1.1**. Development builds use `-SNAPSHOT`. Download links below identify previously published builds. [Release process](docs/maven-central.md)

The quick start builds the current checkout. The gallery and hosted guides
follow successful deployments from `main`. For a reproducible installation,
choose a tag or record `git rev-parse HEAD`. [Compare versions and targets](docs/compatibility.md).

| Distribution | How to use it |
| --- | --- |
| Current checkout | [Build and test the PPML module](docs/developer-guide.md#verify-the-ppml-module) or [build the browser package locally](docs/npm.md#build-the-npm-archive). PPML raster proofs use RGB and lose the original CMYK plates. |
| [Java 0.1.0-alpha.3](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3) | Download the JAR, POM and checksums. Include the [Maven runtime dependencies](docs/user-guide.md#embed-the-library). |
| [Browser package on npm](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3) | [Display the first page in HTML](tools/teavm/npm/README.md#display-the-first-page) or [use TypeScript](docs/npm.md#use-typescript). |
| [Tagged source](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.3) | Review the [changes in the third alpha](docs/releases/0.1.0-alpha.3.md) or [build and test the npm archive](docs/npm.md#build-the-npm-archive). |

To embed the renderer in a web app, install the tested version and keep the lockfile.

```sh
npm install --save-exact --ignore-scripts @carstenhammer/afp@0.1.0-alpha.3
```

The **npm module** provides a browser API and worker. The [complete viewer](docs/browser-rendering.md#build-the-viewer) adds navigation, field inspection and comparison. See the [installation guide](docs/npm.md#install-from-npm) to check the current `latest` and `alpha` tags or install offline.

The development builds of AFP and [JavaPostScript](https://github.com/carstenartur/JavaPostScript) resolve [Document Core](docs/document-core.md#building-the-consumers) through [BOM 0.1.0 on Maven Central](https://central.sonatype.com/artifact/io.github.carstenartur/document-bom/0.1.0). Keep older JARs with embedded classes in separate installations.

## What we verify

- [PPML checks](docs/ppml.md#reproduce-the-checks) verify recipient boundaries and shared artwork. The offline test compares all 207,360 pixels of two pages with an independently generated reference.
- [External AFP comparison](docs/rafptor-comparison.md) covers 20 verified inputs, 404 structured fields and three source pages. It distinguishes field preservation, resource checks and rendering.
- [Visual comparisons](docs/visual-fidelity.md) check 528,832 pixels in six external resources and compare generated AFP pages with independently rasterized PDFs.
- [Browser colour tests](docs/browser-rendering.md#manual-icc-regression-on-macos) compare two CMYK profiles against Java in Chromium, Firefox and Safari. They measure digital output before device calibration.
- [CMYK plate checks](tools/press-check/plates.md) found zero changed samples in each of four exports of `bim.afp`. The [pdf0 and pypdf checks](docs/production-pdf.md#check-the-finished-file) cover part of PDF/X-4 and PDF/VT-1. Ask the printer for a production preflight and proof.
- [600 dpi measurements](docs/raster-600.md) report memory use and pixel comparisons for specific jobs. [Architecture](docs/architecture.md) explains what remains in memory between pages.

## Keywords

- **Print streams** · Advanced Function Presentation (AFP), MO:DCA, PTOCA, PPML, variable data printing
- **Output** · PDF, PDF/A, experimental PDF/X and PDF/VT, SVG, PCL
- **Technology** · Java, Java2D, ICC, OpenType, TeaVM, WebAssembly

<a id="origin-license-and-citation"></a>

## Origin

This is an independent **AI-assisted implementation** based on public AFP and PPML specifications. The [provenance record](docs/provenance.md) describes the clean-room approach, references, interoperability work and limits of validation.

## License

The [MIT License](LICENSE) allows commercial use, modification and distribution
of the original code. Include the copyright and permission notices in all copies
or substantial portions of the software. The software comes without warranty.

Dependencies, fonts, profiles and input documents retain their own terms. Keep customer documents out of public issues. [Contribute](CONTRIBUTING.md) · [Report a vulnerability privately](SECURITY.md)

## Citation

Cite Carsten Hammer, *AFP for Java*, [DOI 10.5281/zenodo.25653171](https://doi.org/10.5281/zenodo.25653171). Include the tag or commit you used. [Citation metadata](CITATION.cff)
