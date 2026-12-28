# AFP for Java

Working branch · [PDF input, PCL text, logical content and XSL-FO](docs/document-jobs.md#additional-channels) are available in the integration build.

[![Java CI](https://github.com/carstenartur/afp/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/carstenartur/afp/actions/workflows/ci.yml)
[![FOP interoperability](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml/badge.svg?event=pull_request)](https://github.com/carstenartur/afp/actions/workflows/fop-interoperability.yml)
[![MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Read Advanced Function Presentation print streams in Java, inspect their structure and render supported pages to [PDF or PDF/A-2b](docs/pdf.md), SVG or Java2D. Each page is delivered as it becomes available. A caller can inspect the first page without retaining the rest of the job.

**Status** · Experimental Java 25 library · Maven 3.9+ · Build from source.
The supported subset covers text, images, fonts, overlays, page segments and GOCA paths. Callers can supply [external AFP resources](docs/user-guide.md#supply-an-afp-resource-library). Validate output against an independent reference before using it for print or archival decisions. [Check compatibility](docs/user-guide.md#compatibility) before processing a new document family.

[User guide](docs/user-guide.md) · [Developer guide](docs/developer-guide.md) · [Design and evidence](docs/README.md) · [Security](SECURITY.md) · [Deutsch](README.de.md)

**[Open the live AFP gallery](https://carstenartur.github.io/afp/)** · [Try the AFP gallery with three samples or your own file](docs/browser-rendering.md#afp-gallery)

[npm @carstenhammer/afp](https://www.npmjs.com/package/@carstenhammer/afp) · [Zenodo · All versions](https://doi.org/10.5281/zenodo.25653171)

Get [0.1.0-alpha.2 on GitHub](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.2) or run `npm install @carstenhammer/afp@0.1.0-alpha.2`. See the [release notes](docs/releases/0.1.0-alpha.2.md) for the differences from the development build.

[Portable document jobs](docs/document-jobs.md) connect both interpreters to PDF, standalone SVG pages and banded raster output with shared limits.

## Examples from the current source

- [Convert AFP to PDF](docs/pdf.md#try-afp-to-pdf) and check a one-page sample with Poppler.
- [Import AFP into Docling](tools/docling/README.md) with a local Java and Python adapter.
- [Compare the supported subset](docs/rafptor-comparison.md) against external field and page counts.

## Development build

This branch includes [document-core](document-core/README.md), a Java 21
library shared with [JavaPostScript](https://github.com/carstenartur/JavaPostScript/tree/dev/channel-adapters).
AFP still builds on JDK 25. The browser worker can run JavaScript or
WebAssembly GC. Use [raster bands](docs/browser-rendering.md#raster-output)
for high-resolution pages. The [600 dpi measurements](docs/raster-600.md)
cover memory, throughput and pixel comparisons on specific inputs.

The gallery and npm links above may point to earlier builds. The commands
below select the source branch described here.

### Standalone or combined Java build

For AFP alone run `mvn -B clean verify` with Java 25. The default artifact
contains the common rendering classes. To use both interpreters on the
same classpath, follow the [joint reactor instructions](document-core/README.md#building-the-consumers).
This builds two thin JARs and one shared core without a registry download.
The [PostScript comparison](https://github.com/carstenartur/JavaPostScript/pull/217)
covers PS and EPS. Use the [AFP results](docs/raster-600.md) for AFP inputs.

## Render your first page

Run the following in a POSIX shell with JDK 25 and Maven on PATH.

```sh
git clone --branch dev/channel-adapters https://github.com/carstenartur/afp.git
cd afp
mvn -B verify org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java
```

Open `page-1.svg` in the printed directory. The [example](examples/RenderAfp.java) creates a synthetic one-page document with **Hello, AFP!** at (36, 72) points. Pass a file path as the last argument to try a self-contained AFP stream. The example creates a fresh directory on every run. See the [Windows commands and troubleshooting](docs/user-guide.md).

## Choose a workflow

| Goal | Start with | What you get |
| --- | --- | --- |
| Inspect fields or preserve unknown field bodies | [StructuredField](src/main/java/io/github/carstenartur/afp/StructuredField.java) | Raw identifiers, flags and bytes |
| Check nesting and count pages | [AfpParser](src/main/java/io/github/carstenartur/afp/AfpParser.java) | Synchronous structural events |
| Render pages or inspect resolved marks | [AfpPageReader](src/main/java/io/github/carstenartur/afp/AfpPageReader.java) | Page geometry, text, paths, images and transforms |
| Supply approved fonts | [FontLibrary](src/main/java/io/github/carstenartur/afp/FontLibrary.java) | Reusable index of local fonts and collections |

Structural acceptance alone does not establish that every resource can be resolved or rendered. A missing font can stop rendering after earlier pages have already been delivered.

## Complex Unicode text

The optional [HarfBuzz integration](docs/user-guide.md#shape-complex-unicode-text-with-harfbuzz) shapes UCT runs with language selection, ligatures, kerning, mark positioning and vertical metrics. [Variable axes and color palettes](docs/user-guide.md#select-variable-axes-and-color-palettes) support variable outlines and layered COLR/CPAL fonts in SVG and Java2D. [Advanced color glyphs](docs/user-guide.md#advanced-color-glyphs) include COLR v1 gradients and compositions, static OpenType SVG and PNG, JPEG, TIFF and uncompressed strikes. The [TeaVM viewer](docs/browser-rendering.md) opens individual pages with embedded fonts and collections, vertical Unicode text, GLC, variable fonts, vector color compositions, mixed EBCDIC text, FOCA raster and Type 1 glyphs, JPEG and CCITT images. The default Java reader requires no separate native installation.

## Origin and verification

This project was developed as an independent **clean-room implementation with AI assistance**, using public AFP format documentation. We checked behavior against AFP output generated by other software, including Apache FOP, and against synthetic and malformed test files. The [provenance and validation notes](docs/provenance.md) distinguish those checks from printer certification.

The project is licensed under [MIT](LICENSE). Dependencies and input fonts retain their own licenses. For a reproducible report, include the Git revision and a minimal synthetic example. [Contribute](CONTRIBUTING.md) or [report a security issue privately](SECURITY.md).
