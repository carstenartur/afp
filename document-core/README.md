# Document Core

`io.github.carstenartur:document-core:0.1.0-SNAPSHOT` is a standalone MIT Java 21
library with no runtime Maven dependencies. It can be built from this directory
alone with `mvn verify` or installed locally with `mvn install`. The sources
originate in AFP and JavaPostScript (including revision ec052966 of the latter).
Each interpreter owns its input, resource scopes and print policy.

## Building the consumers

Use JDK 25 for both interpreters. With sibling checkouts of afp and JavaPostScript,
run the following from the AFP checkout. The path is relative to integration/pom.xml.

```sh
mvn -f integration/pom.xml -Ddocument.core.jar -Dpostscript.dir=../../JavaPostScript verify
```

This reactor builds one copy of the core and uses that artifact for both interpreters.
For separate builds install the core first, then use `mvn -Ddocument.core.jar verify`
in AFP and `mvn verify` in JavaPostScript. The latter requires the snapshot locally
until a release is published. AFP's ordinary standalone build compiles the library
sources directly for existing single-JAR users. Use the binary profile when mixing
the two interpreters to avoid duplicate classes. The AFP preview compiles the same
portable sources against java.base. JavaPostScript's TeaVM profile consumes the JAR.

## Ownership and limits

| Package | Shared behavior | Consumer responsibility |
|---|---|---|
| document | Page replay, paths, strokes, clipping, images and text | Interpret coordinates and resolve resources |
| font | Unicode cmap formats 0, 4, 6, 10, 12 and 13, Type 1 charstring tokens, fixed-instance variation metrics and bounded TrueType fitting | FOCA mappings, PostScript font dictionaries, shaping, font embedding permissions |
| raster | MSB-first T.4/T.6, sequential/progressive JPEG, 4×4 polygon scan conversion and page rasterization | Choose codecs and enforce document budgets. The portable JPEG decoder caps input and output samples at one million each |
| desktop | ImageIO JPEG, CCITT strip reader, sRGB checks and AWT adapters | Supply trusted color profiles, RGB or straight ARGB surfaces and fallbacks |
| pdf | PdfDocument for neutral pages, PdfObjects for both native and portable output, shared XMP, output intent, file ID, page tree and xref | Supply fresh identifiers, validate color policy and discard partial output on exceptions |

Use one mutable writer and scan converter per stream or destination. Polygon
coordinates increase upward. Unsupported paths return false before drawing.
AFP exposes this path through Java2DRenderer.renderRgb for opaque fills. The
ordinary Graphics2D path still handles transparency, patterns and transformed marks.
The desktop package requires java.desktop. ScanConverter and RasterPage use
java.base and also compile with TeaVM. RasterPage replays filled contours,
cubic curves, simple affine line strokes, rectangular clips, sRGB gradients
and transformed images onto up to four million white-backed pixels.
Desktop callers keep the 64-vertex fast path with Java2D fallback.
The portable page sink admits up to 3,456 path commands and 3,072 flattened
vertices. Sparse contours use an edge-count preflight to bound scanline sorting.
Use the host callbacks for text and JPEG. Unsupported operations abort the page.

Run tools/teavm/test_raster.py after building the AFP consumer. The optional
tools/teavm/check_raster_corpus.py takes AFP paths and a --pdf-dir with matching
files named input.afp.pdf. It reports direct coverage, SVG fallback, blank pages
and the mean absolute RGB channel difference against MuPDF at 600 × 800.
The comparison uses the JVM export as a consistency check. Both outputs share
the AFP interpreter, so this check cannot establish fidelity to a printer.

PDF/A-2b is an output target. Validate each final file independently, especially
when using a custom profile or new content producer. See the AFP PDF guide and
JavaPostScript document-core guide for reproducible checks.
