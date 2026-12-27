# Developer guide

[Home](../README.md) · [User guide](user-guide.md) · [Contributing](../CONTRIBUTING.md)

## Reproduce the build

Use JDK 25 including java.desktop and Maven 3.9+. Verify JAVA_HOME with `mvn -version`. On Ubuntu, install the same test fonts as Java CI to exercise the PFB and collection cases.

```sh
sudo apt-get update
sudo apt-get install -y fonts-urw-base35 fonts-noto-cjk fonts-dejavu-core
mvn -B clean verify
```

Maven generates the ANTLR parser from [ModcaParser.g4](../src/main/antlr4/io/github/carstenartur/afp/internal/ModcaParser.g4). Never edit generated classes. Compiler warnings fail the build. Check `target/surefire-reports` for assumptions, skipped tests and failures. Missing optional fixtures can reduce local coverage.

## Build with JavaPostScript

The default build includes the core sources. For a combined application,
use the [integration reactor](../document-core/README.md#building-the-consumers)
with sibling checkouts of AFP at `dev/streaming-baseline` and JavaPostScript
at `dev/document-core-217`. Set `-Ddocument.core.jar` so both consumers
use one artifact. Avoid mixing a standalone AFP JAR and a separate core
JAR on the same classpath. Source and binary builds should use separate
clean output directories.

## Find the right layer

| Change | Entry point | Regression check |
| --- | --- | --- |
| Field length or stream framing | StructuredField | Short reads, truncated headers, unknown body round trip |
| Legal field order | AfpParser and ModcaParser.g4 | One positive sequence and one minimal invalid permutation |
| Object scope or page lifecycle | AfpPageReader and PageEnvironment | No state leaks into the next page or read |
| Text controls | TextObjectReader, PtxStream and PtocaReader | Every split point, invalid lengths and incomplete EPT |
| Glyph selection and placement | UnicodeFace, VerticalSubstitution and PtocaTextInterpreter | Glyph IDs, advances, direction, position and both renderers |
| Output | PageModel, SvgRenderer and Java2DRenderer | Compare the same resolved page and preserve clip transforms |

Read the [architecture](architecture.md) and [font reference](foca-resource-architecture.md) before extending a profile. Tests in [the Java test tree](../src/test/java/io/github/carstenartur/afp) use package access for low-level fixtures.

## Iterate on a regression

```sh
mvn -B -Dtest=UnicodeFontTest,FocaRasterFontTest,PtocaOrientationTest test
mvn -B -Dtest=PageStreamingLoadTest -Dafp.load.pages=10000 -Dafp.load.text=true -Dafp.load.image=true '-DargLine=-Xmx128m -Djava.awt.headless=true' test
```

1. Record specification edition, field ID, failing offset and expected behavior. Strip data down to synthetic fields. Never upload a production print job.
2. Assert the decoded values separately from the rendered result. A visually plausible page can have an incorrect cursor.
3. Add a negative case. Verify that a broken chain publishes no partial glyphs and that earlier valid pages are handled as documented.
4. Run the focused suite, full verification and relevant workflows. Record environment, commit and input provenance.

For a trusted local file, run the opt-in probe with an absolute path. Its diagnostics can reveal identifiers. Keep logs private.

```sh
mvn -B -Dtest=ExternalAfpProbeTest -Dafp.external.file=/absolute/path/to/sample.afp test
```

## Verification matrix

- [Java CI](../.github/workflows/ci.yml) runs Maven verification, including the class-file architecture test, and exercises the documented sample.
- [FOP interoperability](../.github/workflows/fop-interoperability.yml) generates input independently, checks fonts, positions, paths and images and compares selected output with PDF-derived reference geometry. Tests using substitute fonts are diagnostic.
- [Streaming load](../.github/workflows/streaming-load.yml) varies page counts and content with a 128 MiB heap.
- [Rendering load](../.github/workflows/rendering-load.yml) runs multiple backends on the same runner. Preserve warmups, repetitions, order and resource limits for comparisons.

Path filters select the applicable workflows. A green run demonstrates behavior on the covered fixtures. It does not certify complete AFP support. Consult [provenance](provenance.md) before adding a sample.

## Before opening a pull request

Run `git diff --check`, inspect staged files and update behavior, limits and examples together. The public API should explain ownership of streams, mutability, units and failure behavior. Keep the underlying representation independent of renderers. For release preparation see [publication](publication.md).

## Exercise native shaping

Use HarfBuzz 7+ and Python FontTools. On Ubuntu 24.04 install `libharfbuzz0b`, `libcairo2`, `librsvg2-2`, `fonts-noto-color-emoji` `python3-fonttools` and `python3-pil` in addition to the test fonts. Generate the fixture after cleaning and before running the native suite.

```sh
/usr/bin/python3 tools/make-test-font.py
mvn -B -Dafp.test.harfBuzz=true -Dtest=UnicodeFontTest,ColorGlyphTest test
```

Java CI sets the property and requires the native fixtures. The FOP job compares AFP with an embedded font and one UCT payload against an equivalent external mapping and two PTX fields. The test injects the UCT controls. The FOP generator supplies the document envelope and embedded sfnt.

When changing HarfBuzzLayout, check ABI widths, ownership of every pointer, glyph IDs, font collection indices, baseline signs and total advances. Run the ordinary Java configuration without JNA as well. See the [native layout contract](foca-resource-architecture.md#harfbuzz-uct-engine).

The [fixture generator](../tools/make-test-font.py) builds two original width masters, solid color layers and two palettes. Its output stays under target. The tests verify intermediate and endpoint advances, glyph geometry, opacity, layer order, SVG colors and composited Java2D pixels. They also compare UCT, TRN and explicit GLC placement. Never commit generated font binaries.

ColorGlyphTest checks three gradient types, a clipped multiply composition, shared compressed SVG glyphs, PNG strike bearings and rotation, raster budgets and unsafe SVG rejection. The generated files stay in target. A system Noto Color Emoji font provides an independent CBDT case. For a renderer regression, compare the intermediate Image pixels first, then the embedded PNG or Java2D output.
