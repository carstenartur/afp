# Developer guide

[Project home](../README.md) · [Documentation](README.md) · [User guide](user-guide.md) · [Contributing](../CONTRIBUTING.md)

Start with a standalone build. Use the same synthetic input to check
the decoded fields, resolved page and final output. That separation
helps distinguish a parser error from a rendering difference.

| Task | Start here |
| --- | --- |
| Check a checkout and its examples | [Reproduce the build](#reproduce-the-build) |
| Work on variable print jobs | [Verify the PPML module](#verify-the-ppml-module) |
| Track down a defect | [Find the right layer](#find-the-right-layer) and [run a focused test](#iterate-on-a-regression) |
| Work on fonts or glyphs | [Exercise native shaping](#exercise-native-shaping) |
| Use both interpreters in one application | [Build with JavaPostScript](#build-with-javapostscript) |
| Choose evidence for a change | [Verification matrix](#verification-matrix) |

## Reproduce the build

Use JDK 25 including `java.desktop` and Maven 3.9 or later. Run these
commands in a POSIX shell at the repository root. Check that Maven and
the shell select the same JDK.

```sh
java -version
mvn -version
mvn -B clean verify
```

Maven generates the parser from [ModcaParser.g4](../src/main/antlr4/io/github/carstenartur/afp/internal/ModcaParser.g4).
Make grammar changes in that file. The [build](../pom.xml) enables
`-Xlint:all` and `-Werror`. Review `target/surefire-reports` for failures
and skips. Optional font fixtures and native libraries affect coverage.
To use the full Java CI fixture set, follow [the native setup](#exercise-native-shaping).

### Verify the PPML module

The root build verifies AFP. For the [PPML profile](ppml.md#supported-print-profile),
use the [separate reactor](../ppml/reactor.xml) to build the AFP dependency
from the same checkout. The offline layout check needs Pillow and
Poppler's `pdftocairo` (`python3-pil` and `poppler-utils` on Ubuntu).

```sh
mvn -B -f ppml/reactor.xml -pl :ppml -am verify \
    org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
python3 ppml/check_interop.py
```

The [independent check](ppml.md#reproduce-the-checks) builds a ZIP in
Python, compares pixels from the Java PDF with a reference layout, then
reads the Java writer's package with Python. Inspect the module's JUnit
results in `ppml/target/surefire-reports`. To test PostScript placement
also run the [JavaPostScript example](ppml.md#use-javapostscript).

The [gallery example](../tools/teavm/PpmlSample.java) exercises the writer
with two recipients and a shared background. After the [viewer build](browser-rendering.md#build-the-viewer),
run the following in the same shell to inspect the generated ZIP.

```sh
java -cp "ppml/target/classes:$(cat ppml/target/classpath.txt)" \
    io.github.carstenartur.ppml.PpmlTool inspect target/viewer/samples/muster.zip
```

Expect two documents, three pages, four sources and six occurrence references.

When adding an instruction, check its position in `PpmlProfile`, its
resource scope in `PpmlResources` and its visible effect in `PpmlRenderer`.
Add a valid fixture and one case that must fail in the [PPML tests](../ppml/src/test/java/io/github/carstenartur/ppml).
Include the specification clause and location in diagnostics. The
[browser reader](../tools/teavm/viewer/ppml.mjs) has its own supported
subset. Test changes with the [local file picker and API checks](../tools/teavm/check_ppml.py)
in the [browser workflow](../.github/workflows/browser.yml).

### Check examples and documentation

Use Python 3.10 or later. The two MIT-licensed Markdown packages are
build dependencies only. The commands below assume the generated test font
and Noto collection from [the Ubuntu setup](#exercise-native-shaping).
On another system pass the installed collection path to `CheckExamples`.

```sh
python3 -m venv target/docs-env
. target/docs-env/bin/activate
python3 -m pip install --require-hashes -r tools/docs/requirements.txt
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
python3 tools/check-docs.py
AFP_CP="target/classes:$(cat target/classpath.txt)"
javac -Xlint:all -Werror -cp "$AFP_CP" -d target/doc-examples \
    target/doc-examples/*.java examples/MakeCookbookJob.java tools/docs/Check*.java
java -cp "target/doc-examples:$AFP_CP" CheckExamples target/boxes.ttf \
    /usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc
java -Xmx128m -cp "target/doc-examples:$AFP_CP" CheckLimits
python3 tools/check-cookbook.py
java -cp "$AFP_CP" examples/RenderAfp.java
```

The Markdown check resolves local files and heading fragments. It extracts
complete Java classes and the [archive profile](nop-profiles.md#select-a-profile).
`CheckExamples` runs each class on synthetic inputs. Inline fragments that
require caller variables are illustrative. `CheckLimits` reads the [raster
table](document-core.md#high-resolution-replay) and exercises
accepted and rejected bounds. The [cookbook](cookbook.md#verify-the-recipes)
checks the output of the standalone recipes. Expect `Pages rendered = 1` and
**Hello, AFP!** in the new `page-1.svg` from the last command.

### Preview the documentation site

In the same Python environment, build and serve the guides separately
from the viewer. The search index is local to the site. Press **/** to
search, arrow keys to select a result and **Enter** to navigate.

```sh
python3 tools/docs/portal.py
python3 tools/docs/check_site.py target/manual
python3 -m http.server 8836 --bind 127.0.0.1 --directory target/manual
```

Open [the local manual](http://127.0.0.1:8836/). To add a guide, register
its path and navigation label in [the generator](../tools/docs/portal.py).
Keep existing filenames and heading anchors stable for viewer help links.
The link checker covers local destinations and search entries. It skips
external websites. Links into the gallery require the integrated build.

For an integrated preview, [build the viewer](browser-rendering.md#build-the-viewer)
and run `python3 tools/teavm/pages.py` with a fresh `target/site` directory.
Then run `python3 tools/docs/check_site.py target/site/afp/docs` and serve
`target/site` instead of `target/manual`. With Playwright and Chromium
installed, run `python3 tools/docs/test_portal.py http://127.0.0.1:8836/afp/`
from another terminal to test search, mobile navigation and viewer help.
The [browser workflow](../.github/workflows/browser.yml) publishes these files
together on successful deployments from `main`. Documentation-only changes
outside its path filters are checked by Java CI and go live on the next
Pages deployment. [npm integration checks](npm.md#build-the-npm-archive)
run against the packed browser module.

## Find the right layer

| Change | Entry point | Regression check |
| --- | --- | --- |
| Framing | `StructuredField` | Short reads, truncated headers and unknown fields that round-trip exactly |
| Field order | `AfpParser`, `ModcaParser.g4` | One valid sequence and one minimal invalid permutation |
| Object scope | `AfpPageReader`, `PageInterpreter`, `FormResources` | No state leaks into the next page or read. Validate wrapper and object names separately. |
| Text controls | `TextObjectReader`, `PtxStream`, `PtocaReader` | Every split point, invalid lengths and incomplete controls at end of text |
| Fonts and glyphs | `PageFontResources`, `CodedFontMapping`, `PtocaTextInterpreter` | Code page, glyph IDs, advances, direction and placement |
| Images | `ImageObjectReader`, `ObjectEnvironment`, `StandaloneImage` | Dimensions, position, exact pixels and strict rejection of malformed inputs |
| Rendering | `PageModel`, `SvgRenderer`, `Java2DRenderer` | Same page and transforms across backends, including clips |
| Export | `DocumentJob`, `PdfDocument` | Resource limits, incomplete output and a second reader's interpretation |
| PPML XML and ZIP | `PpmlInput`, `PpmlJob.read` | Conflicting paths, missing attachments, forbidden references and expansion limits |
| Variable content | `PpmlWriter`, `PpmlConversions`, `PpmlPdfInput` | One shared object, distinct placements and exact recipient boundaries in both directions |
| Cross-format comparison | `JobComparison` | Insertions, moves, repeated images and changed pages at a fixed resolution |

See the [architecture](architecture.md), [font reference](foca-resource-architecture.md)
and [portable document jobs](document-jobs.md). The [Java tests](../src/test/java/io/github/carstenartur/afp)
use package access for low-level fixtures.

## Iterate on a regression

1. Record the specification edition, field ID, failing offset and expected behavior. Reduce the input to synthetic fields.
2. Assert decoded values separately from the rendered result. A plausible page can conceal an incorrect text cursor.
3. Exercise invalid input. Check that a broken chain publishes no partial glyphs and that earlier valid pages are handled as documented.
4. Run the relevant focused tests below, then the standalone build. Record the revision, environment and input provenance.

### Resource and text tests

```sh
mvn -B -Dtest=LegacyFormMapTest,ResourceLibraryTest,StandaloneImageTest,ObjectEnvironmentTest test
mvn -B -Dtest=UnicodeFontTest,FocaRasterFontTest,PtocaOrientationTest test
```

### Streaming under a memory limit

The following local run uses 10,000 pages with text and images. For
comparisons, hold the heap, inputs, warmup and repetitions constant.

```sh
mvn -B -Dtest=PageStreamingLoadTest -Dafp.load.pages=10000 \
    -Dafp.load.text=true -Dafp.load.image=true \
    '-DargLine=-Xmx128m -Djava.awt.headless=true' test
```

### External data

Use an authorized local copy outside the checkout. The probe can expose
identifiers in diagnostics. Keep logs private.

```sh
mvn -B -Dtest=ExternalAfpProbeTest -Dafp.external.file=/absolute/path/to/sample.afp test
```

For the [Rafptor comparison](rafptor-comparison.md#reproduce-locally),
the offline checker accepts caller-supplied files. It verifies SHA-256,
field counts, source page counts, byte preservation and expected
rejections. An image or resource may contain no source pages.
Follow the [external data policy](external-afp-corpus.md#fixture-admission-policy)
before adding inputs. Never upload production print jobs or licensed fonts.

## Exercise native shaping

Use HarfBuzz 7 or later. The Ubuntu setup below follows
[Java CI](../.github/workflows/ci.yml) and installs the Type 1, CJK,
TrueType and color emoji test fonts as well as native libraries and
the Python tools used to generate fixtures.

```sh
sudo apt-get update
sudo apt-get install -y fonts-urw-base35 fonts-noto-cjk fonts-dejavu-core \
    fonts-noto-color-emoji libharfbuzz0b libcairo2 librsvg2-2 \
    python3-fonttools python3-pil
mvn -B clean
/usr/bin/python3 tools/make-test-font.py
mvn -B -Dafp.test.harfBuzz=true -Dtest=UnicodeFontTest,ColorGlyphTest test
```

The [fixture generator](../tools/make-test-font.py) writes original
font files under `target/`. Cleaning again removes them. To run the
entire native suite while keeping the fixtures, use
`mvn -B -Dafp.test.harfBuzz=true verify`. Keep generated binaries out of Git.

- `UnicodeFontTest` checks advances, glyph geometry and placement at
  variable font instances. Compare UCT, TRN and explicit GLC behavior.
- `ColorGlyphTest` covers gradients, clipped composition, compressed
  SVG, bitmap placement and unsafe inputs. Compare intermediate pixels
  before inspecting an embedded PNG or a Java2D surface.
- For changes to `HarfBuzzLayout`, check ABI widths, pointer lifetimes,
  glyph IDs, collection indices, baseline signs and total advances.
  Exercise the [default Java reader](user-guide.md#fonts-and-text) as
  well. See the [native layout contract](foca-resource-architecture.md#harfbuzz-uct-engine).

## Build with JavaPostScript

Use JDK 25. Each interpreter resolves [Document Core](document-core.md#building-the-consumers)
through the same Maven BOM. Build the two projects independently. For a
local integration check with neighboring checkouts, run from the AFP root.

```sh
mvn -B -f ../JavaPostScript/pom.xml clean verify
mvn -B clean verify org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
CP="target/classes:../JavaPostScript/target/classes:$(cat target/classpath.txt)"
java -cp "$CP" integration/PrintInputs.java
```

The [example](document-jobs.md#compare-afp-and-postscript) uses both service
registrations. Use only a trusted class path. Remove previously bundled
libraries from a combined installation before upgrading.

### Package changes

`SheetPlan` stays in `io.github.carstenartur.document.print`. Update
imports of the following classes under `io.github.carstenartur.document`
when recompiling development applications.

| Previous name | Current name | Artifact |
| --- | --- | --- |
| `print.Pcl5e` | `pcl5e.Pcl5e` | `document-pcl` |
| `print.PwgRaster` | `pwg.PwgRaster` | `document-pwg` |
| `print.IppPrinter` | `ipp.IppPrinter` | `document-ipp` |
| `pdf.PdfSource` | `input.pdf.PdfSource` | `pdf-input` (optional AFP adapter) |

## Verification matrix

Workflow filters determine which jobs run for a change. Use the matrix
to interpret an existing result and identify gaps in coverage.

| Check | Evidence | Important boundary |
| --- | --- | --- |
| [Java CI](../.github/workflows/ci.yml) | AFP and PPML reactor, independent PPML layout check, architecture, native fixtures, guide links, Java examples, cookbook and raster limits | The release artifact contains the AFP JAR. PPML builds separately. |
| [FOP interoperability](../.github/workflows/fop-interoperability.yml) | Independently generated AFP and reference PDF geometry, text, paths and images | Substitute font runs are diagnostic |
| [Browser preview](../.github/workflows/browser.yml) | Packed npm examples, PPML ZIP and document index, Chromium, Firefox, WebKit, Safari and site navigation | Distinguish Playwright WebKit from Safari on macOS. The iPad simulator checks the deployed AFP ticket. |
| [ICC regression](../.github/workflows/icc-regression.yml) | [Two external CMYK profiles compared with JVM results](browser-rendering.md#manual-icc-regression-on-macos) | Manual Linux and macOS workflow. Digital sRGB differences do not measure printed color. |
| [Streaming load](../.github/workflows/streaming-load.yml) and [rendering load](../.github/workflows/rendering-load.yml) | Throughput, heap behavior and backend comparisons | Compare matched inputs, runner, execution order and limits |
| [Visual fidelity](visual-fidelity.md) | Foreground overlap, RGB error, geometry and native image samples | Specific generated layouts and six external FOP resources |
| [Docling adapter](../tools/docling/README.md) | Python tests of text order, table cells, embedded pictures and malformed input. Java CI runs them for PRs changing `tools/docling/`. | Estimated boxes, optional layout heuristics, no OCR |

## Before opening a pull request

- Run `git diff --check` and inspect the staged files, including generated artifacts.
- Update the compatibility table, examples and limits together. Explain stream ownership, units and failure behavior for public APIs.
- Report the focused tests, JDK, operating system, inputs and any skipped checks. Keep implementation changes independent of renderer-specific assumptions.
- Verify [provenance](provenance.md) and [contribution requirements](../CONTRIBUTING.md). Include only material you can license under MIT.
