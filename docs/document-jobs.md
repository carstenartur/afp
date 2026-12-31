# Portable document jobs

[Documentation](README.md) · [Rendering contracts](rendering.md) · [Document Core](document-core.md)

A document job connects a page source to a target. Use one job for one
output. A standalone AFP build is enough for AFP input. Combining AFP
and JavaPostScript requires [compatible Document Core artifacts](document-core.md#building-the-consumers).

| Task | API and guide |
| --- | --- |
| Discover a reader or writer and authorize capabilities | [Select document plugins](#select-document-plugins) |
| Find color pages, estimate costs or compare AFP and PostScript | [Analyze a print job](#analyze-a-print-job) · [Compare AFP and PostScript](#compare-afp-and-postscript) |
| Read a PPML job, build a proof or compare formats | [PPML sources and recipient ranges](#ppml-sources-and-recipient-ranges) |
| Write PDF, PDF/A-2b or high-resolution raster output | [Connect inputs and outputs](#connecting-inputs-and-outputs) |
| Write an SVG for each page | [Portable SVG](#portable-svg-pages) |
| Handle partial output and enforce limits | [Lifecycle](#lifecycle-and-failure) · [Memory accounting](#memory-accounting) |
| Prepare shared output targets | [PCL 5e](production.md#check-sheets-and-produce-pcl), [PWG Raster and IPP](production-ipp.md), [PDF/X-4 and PDF/VT-1](production-pdf.md) |
| Read PDF or a limited PCL text profile and emit XSL-FO | [Additional channels](#additional-channels) |

## Select document plugins

On the JVM the optional [provider catalog](https://github.com/carstenartur/document-core/blob/main/document-core/src/main/java/io/github/carstenartur/document/spi/PluginCatalog.java)
finds trusted factories on the class path using `ServiceLoader`. Explicitly
select the input and output formats. The catalog does not inspect filenames,
download dependencies or execute document code while selecting a provider.

For a **single AFP page** with caller-owned `InputStream input` and
`OutputStream output`, convert to SVG as follows. The AFP input provider
uses each page descriptor's dimensions. The interface accepts a media
size in points for formats that need it.

```java
var catalog = io.github.carstenartur.document.spi.PluginCatalog.discover(
        Thread.currentThread().getContextClassLoader());
var reader = catalog.input("afp");
var writer = catalog.output("svg");
var source = reader.source(input, 612, 792);
var target = writer.target(output);
var usage = io.github.carstenartur.document.DocumentJob.run(
        source, target, io.github.carstenartur.document.DocumentJob.Limits.DEFAULT);
```

The stream-based SVG provider accepts one page. For jobs with multiple
pages use [SvgTarget with a per-page callback](#portable-svg-pages).
Use [typed constructors](#connecting-inputs-and-outputs) for settings
such as an embeddable PDF font, media choices or external AFP resources.
The available provider IDs and profiles are listed by `catalog.inputs()`
and `catalog.outputs()`. A missing or ambiguous match fails. To select a
specific provider, pass its format, profile, ID and allowed effects, for
example `catalog.output("svg", "default", "svg", java.util.Set.of())`.

**Trust boundary.** Discovery constructs installed factories. Only load
trusted code. Default selection allows no declared side effects. Reading
a PostScript program requires an explicit grant. The application can
supply this selection for trusted jobs on a class path with JavaPostScript.

```java
var ps = catalog.input("ps", "default", "postscript", java.util.Set.of(
        io.github.carstenartur.document.spi.Descriptor.Effect.EXECUTE_CODE));
```

Authorizing a document provider does not change the behavior of another
host such as ImageIO. Keep automatic PostScript ImageIO registration out
of processes that handle untrusted files.

For a fixed application, pass providers directly or build a local
`PluginCatalog.of` with explicit lists. This also works for a browser
build with statically selected providers. Implement `DocumentOutput`
for a new format and expose the factory in
`META-INF/services/io.github.carstenartur.document.spi.DocumentOutput`
for JVM discovery. The [external summary writer](https://github.com/carstenartur/document-core/tree/main/examples/external-writer)
is a complete independent Maven consumer with no interpreter dependency.

### Preserve required properties

The application can create an `io.github.carstenartur.document.spi.ConversionPolicy`
for each job. Check known requirements at page zero with
`writer.target(output, policy, requirements)` before the writer emits a
header. Check later findings on the actual page before applying a substitution.
For example, a proof may explicitly allow a CMYK preview. This permission
does not include flattening a spot color or omitting recipient boundaries.

```java
var policy = new ConversionPolicy(java.util.Map.of(
        ConversionPolicy.Feature.CMYK, ConversionPolicy.Handling.RGB_PREVIEW));
policy.check(1, ConversionPolicy.Feature.CMYK, ConversionPolicy.Handling.RGB_PREVIEW);
```

The policy uses the declarations supplied by the host and writer. The
ordinary `target(output)` call omits preflight. Unknown handling fails
a required check even when other conversions are allowed. Review the
counts and bounded samples in `policy.counts()` and `policy.diagnostics()`.
Propagate failures so the job can abort. Discard partial output.

## Analyze a print job

Use the current AFP checkout, JDK 25 with `java.desktop` and Python 3.
Run these commands from the AFP root on Linux or macOS. The
[gallery generator](../tools/teavm/samples.py) creates sample files locally.

```sh
mvn -B clean compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
AFP_CP="target/classes:$(cat target/classpath.txt)"
tool=io.github.carstenartur.document.analysis.PrintTool
python3 tools/teavm/samples.py
java -cp "$AFP_CP" "$tool" analyze afp target/viewer/samples/meer.afp \
    --dpi 72 --sets 2 --mono 0.01 --color 0.06 --format html > target/meer.html
```

Open `target/meer.html`. The first page carries the color image. The other
999 pages are gray. Two sets cost **20.10** at the example rates, compared
with **20.00** if all nonblank sides use the monochrome rate. The report
lists each source page once. Set count multiplies the totals, including
areas. The tariff charges per emitted side, treats blank sides as free and
uses the same currency unit as the two rates. Both rates default to zero.

| Report field | How to read it |
| --- | --- |
| Appearance | The scanner composites onto white at the selected resolution. Any pixel with unequal RGB channels makes a page `COLOR`. A tiny colored mark can change the charge. |
| Marked and colored | Fractions of all page pixels in JSON, percentages in CSV and HTML. A fully obscured object contributes no visible area. |
| `RGB_ESTIMATE` | Neutral density goes to black and the remaining channel differences to cyan, magenta and yellow. Equivalent areas in cm² depend on the raster. Actual toner mass requires printer-specific calibration. AFP rejects `--plates`. |
| Timings and resources | The JVM measures interpretation and rasterization separately. Resource counts come from one inventory pass. Device processing and printer throughput are outside the measurement. |
| Findings | Look for `TRACE_COLOR` below 0.5% colored area, `LOW_DPI` below 150 ppi, `MEDIA_CHANGE` or `FONT_SUBSTITUTION`. A `TRUNCATED` warning means some findings were omitted. |

Use `--format json` (default), `csv` or `html`. Reports omit printed text
but can contain resource names. Keep them private. Exit status **0** means
success, **1** indicates a difference or a warning or error under
`--fail-on-warning`, and **2** indicates a failed command. Check the status
before using redirected output.

The [AFP provider](../src/main/java/io/github/carstenartur/afp/AfpPrintInput.java)
reads the dimensions of each page from its AFP descriptor. It reports a
warning on pages where unbound text uses its 10 pt monospaced IBM500
fallback, including the gallery example. An unresolved explicit font
selection can still fail. For a strict reader use `new AfpPrintInput(new AfpPageReader())`.
Pass a [configured reader](user-guide.md#supply-an-afp-resource-library)
when the producer supplies font mappings or color profiles.

### Analyze pages in Java

With a caller-owned input stream and a configured `AfpPageReader reader`,
use `JobAnalyzer.scan` to process one side at a time. Positive dpi selects
the raster size from each page, so the two fixed device dimensions here
are unused.

```java
var source = new io.github.carstenartur.afp.AfpPrintInput(reader).source(input, 612, 792);
var usage = io.github.carstenartur.document.analysis.JobAnalyzer.scan(
        source, io.github.carstenartur.document.DocumentJob.Limits.DEFAULT, 0, 0, 72,
        new io.github.carstenartur.document.desktop.PrintRaster.Session(),
        side -> System.out.println(side.number() + " " + side.coverage().appearance()));
```

For a complete in-memory report, call `PrintInput.require("afp").analyze(input, 612, 792, 72, false)`
from `io.github.carstenartur.document.analysis` with a fresh stream.
The scanner accepts up to two billion output pixels per job. The
[replay limits](#capability-and-budget-semantics) also apply. Discard
provisional results if a later page or the trailer fails.

Use one raster session per input. The ordered scan reuses one ARGB strip
within the supplied band limit and clears it before replay. Empty pages
and pages of simple glyph outlines can use taller strips of up to one
million pixels. For graphics, images and native text the scan keeps its
192-row grid to preserve edge rounding. The combined preview and coverage
API keeps the browser's 96-row grid for that content. Byte limits and clip
mask space can further reduce either strip height.

JVM text rendering keeps up to 32 font faces and 512
rendered glyph runs per session. The cached tiles together hold at most
1 MiB of pixels. Color, transform, placement and strip dimensions must
match for reuse. Jobs with outlined text benefit from strip reuse.
Discard the session after the job because tile keys may contain text.

## Compare AFP and PostScript

Use two current checkouts with compatible versions of the shared modules.
The following commands build both consumers independently on JDK 25 and
obtain the runtime dependencies from AFP.

```sh
mvn -B -f ../JavaPostScript/pom.xml clean verify
mvn -B clean verify org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
CP="target/classes:../JavaPostScript/target/classes:$(cat target/classpath.txt)"
java -cp "$CP" integration/PrintInputs.java
```

The [integration example](../integration/PrintInputs.java) generates matching
AFP and PostScript jobs in memory. It checks blank, black, cyan and small red
marks, then detects changes, insertions, removals and moves. For packaged
use, replace the two class directories with their corresponding JARs.
Keep both `META-INF/services` entries so `PrintInput.require("afp")` and
`PrintInput.require("ps")` can discover the providers.

For your own files, supply the default PostScript width and height in points.
The example assumes Letter. Use the same fonts and resolution on both systems.

```sh
java -cp "$CP" io.github.carstenartur.document.analysis.PrintTool \
    compare afp approved.afp ps candidate.ps --width 612 --height 792 \
    --dpi 72 --format csv > target/comparison.csv
```

`JobComparison.compare(leftSource, rightSource, 72)` aligns pages by physical
size and exact raster fingerprints. Each input has a one-billion-pixel
budget. Page numbers start at one. Zero marks an absent page. Check
ambiguous matches and recipient boundaries separately, especially when
blank sheets or forms repeat. Add `--text` for mapped text structure or
`--resources` for selected resource information. Up to 32
`--ignore X,Y,W,H` rectangles mask pixels from the top left at the chosen
dpi. Text and resource checks still cover those areas. For AFP field
differences and pixel bounds on corresponding pages, use the
[positional AFP comparison](production.md#compare-a-migration).

The comparison CLI can rasterize its two input files concurrently. Each
input keeps its own reader, memory limits and raster session. Within an
input, page delivery stays sequential. The CLI uses two workers when
the JVM exposes at least two processors and a maximum heap of at least
256 MiB. Add `--serial` to limit peak memory or compare timings with
one active reader. The output and exit status have the same meaning.
For a controlled timing comparison, keep the same files, heap and
processor count in both runs. For example, use
`java -XX:ActiveProcessorCount=2 -Xmx512m` before the class path and
change only the `--serial` flag. Compare the output byte for byte.

In Java, `JobComparison.compare` stays on the calling thread.
Use `JobComparison.compareIndependent(left, right, options)` only when
the sources and resources are independent and can run on worker threads.
On failure, the comparison interrupts unfinished work and waits for both
workers to exit before returning control of the streams.

## Connecting inputs and outputs

Use a fresh input and target per job. The following alternatives assume
caller-owned input and output streams and a configured font or interpreter.
Neither interpreter needs the other one on its classpath.

```java
// AFP
DocumentJob.Source pages = new AfpPageReader().source(input);
```

```java
// JavaPostScript, fixed Letter media in points
DocumentJob.Source pages = PostScriptSource.stream(vm, input, 612, 792);
```

With the optional [PPML module](ppml.md#read-the-xml-on-the-jvm), a
self-contained job supplies the same page interface.

```java
// PPML XML with inline data or a ZIP with its own resources
DocumentJob.Source pages = io.github.carstenartur.ppml.PpmlJob.read(input).source();
```

With any of these sources use the same PDF sink. Supply trusted font bytes for
text. For archival output use the PdfDocument constructor with a verified
sRGB profile, a fresh file ID and an explicit byte ceiling.

```java
var limits = new DocumentJob.Limits(2_000, 500_000_000L, 8_000_000_000L, 4_000_000);
var target = new PdfDocument(output, fontBytes);
DocumentJob.Usage used = DocumentJob.run(pages, target, limits);
```

To rasterize, select a RasterTarget instead of PdfDocument. Provide a
JPEG decoder and text painter where unresolved images and text are
expected. A null provider disables its operation.

```java
var target = new RasterTarget(600, jpeg, text, (page, width, height, top, rows, pixels) -> {
    // Consume only the first width * rows ARGB values before returning.
    writeRows(page, width, height, top, rows, pixels);
});
DocumentJob.run(pages, target, limits);
```

The relevant types are io.github.carstenartur.document.DocumentJob,
io.github.carstenartur.document.pdf.PdfDocument,
io.github.carstenartur.document.raster.RasterTarget,
io.github.carstenartur.afp.AfpPageReader and
io.github.carstenartur.postscript.render.PostScriptSource.

## PPML sources and recipient ranges

Read [the manifest and local resources](ppml.md#read-the-xml-on-the-jvm)
once. The PPML job retains the resolved instructions and referenced bytes.
Pages are borrowed during delivery. An embedded image or PDF can still
fail to decode when a target replays the page.

| Task | API in `io.github.carstenartur.ppml` | Recipient policy |
| --- | --- | --- |
| [Compose a ZIP](ppml.md#write-a-reusable-object) | `PpmlWriter.object` and `page` | Start each recipient with `newDocument = true`. Reuse objects across pages. |
| [Make an RGB proof](ppml.md#convert-a-job) | `PpmlConversions.proof` accepts a `DocumentJob.Source` | For pages 1–2 and 3, pass `List.of(2, 3)`. An empty list puts every page in one document. |
| Exchange PDF/VT-1 | `PpmlConversions.vt1` for export and `PpmlPdfInput.convert` for import | One nonempty PPML document per recipient. Import accepts the Document Core DPart layout and rasterizes each page. |
| [Compare two sources](ppml.md#align-pages-across-formats) | `JobComparison.compare` | Inspect ambiguous pairs and check recipient boundaries separately. Repeated pages can look identical. |

Use the [direct AFP press route](production-pdf.md#which-separations-survive)
when the original CMYK separations matter. An RGB proof loses those
separations along with searchable text and source metadata.

## Lifecycle and failure

DocumentJob calls begin, delivers pages synchronously and calls finish
after the source completes. A failure during begin, interpretation, page
delivery or finalization calls abort. An abort failure is suppressed on the
original exception. The caller must discard partial bytes. Use a temporary
file and rename on success. A delivered page expires as soon as accept
returns, including while a later page is being delivered. The caller
owns streams and must close them. No background queue holds page models.

Both PDF paths use this driver in the browser builds. AFP resolves the
requested range through the existing index. PostScript streams the
program rather than collecting the whole job into a list. Returning a
complete PDF from the PostScript browser API still retains output bytes.
The existing low-level raster navigation API keeps its own cursor and
device limits.

## Capability and budget semantics

Call target.capabilities() before conversion when requirements are known.
The replay guard rejects an unavailable optional operation with the page
number. This is a per-operation check. Unsupported content is never
silently discarded. A supported operation can still fail for an invalid
resource, color or font. There is no automatic conversion to outlines or
raster fallback.

| Capability | PDF | PDF/A-2b | RasterTarget |
| --- | --- | --- | --- |
| Text | Supplied font | Supplied font | Supplied painter |
| JPEG | Supported subset | Supported subset | Supplied decoder |
| Interpolation | Yes | No | Yes |
| Gradient shading | Yes | Yes | Yes |
| Composite print preview | No | No | Yes |

Geometry, clips, transforms and plain pixels are baseline Canvas
operations. Limits apply cumulatively per job to page count, replay
operations (including path segments and text units) and source pixel
visits. Replaying a page for several bands charges every visit. The
band byte cap sets the maximum ARGB destination array size. It must
hold at least one full row. An oversized image is rejected before the
sink invokes its lazy JPEG supplier. The driver cannot prevent a source
from allocating input objects before delivery.

Maintain parser-specific limits on input, instruction count and resource
scopes, renderer limits on caches and PDF output, and a process or worker
limit. These accounting units do not estimate total memory. In particular
font tables, codec scratch space, clipping masks and JVM or browser overhead
are outside the destination band byte cap.

## Portable SVG pages

A fresh standalone SVG document
is delivered for each completed page. Page numbers start at one. Use the
AFP or PostScript source from the examples above.

```java
var memory = new MemoryBudget(64L << 20);
var target = new io.github.carstenartur.document.svg.SvgTarget(memory,
    (number, svg) -> Files.writeString(directory.resolve("page-" + number + ".svg"), svg));
DocumentJob.run(pages, target, DocumentJob.Limits.DEFAULT);
```

Files written before a later error remain with the caller. Stage files in
a temporary directory when publication must be atomic. Each output is a
standalone image with a point-sized viewport. Paths, transforms, nested
clips, RGB and alpha, dashes, reusable outlines, JPEG and straight RGBA
images are supported. Extended axial and zero-inner-radius radial gradients
require both ends padded and the radial focus inside the outer circle.
Unsupported shading and print paints fail. A zero-width stroke becomes a
one-device-pixel non-scaling SVG stroke. Browser font substitution can
change logical text. Fonts are not embedded. Use the native viewer for
specialized typography, AFP labels, patterns and color glyph composition.

The generated AFP TeaVM API exposes
`renderPortableSvg(number, codePage, partners, normalWidth, rounded, reply)`
after openDocument. Use the existing viewer parameters. The callback
receives an error or one SVG. The JavaPostScript raw modules expose
`renderPortableSvg(source, budget, widthPt, heightPt, (number, svg) => …)`
and return the number of pages. Both paths use the same Java sink.
The default viewers and published npm APIs are unchanged.

## Memory accounting

A single-threaded MemoryBudget can be passed to SvgTarget and as the last
argument to RasterTarget. Its leases resize atomically and release on
close. Inspect used(), available() and peak() in bytes. Optional caches
can decline a reservation. Required storage fails when it cannot fit.

* SVG charges four bytes per output UTF-16 unit for builder and result,
  plus the PNG payload and a two-byte estimate per temporary Base64
  character. The default allowance is 64 MiB. It releases the reservation
  when the page callback returns or throws. References to repeated glyphs
  and JPEGs remain local to each page.
* RasterTarget charges the ARGB strip and up to two decoded JPEGs.
  When the second photo cannot fit, only the current photo is kept.
  Leave room for decoding when choosing the strip limit. A required
  image that cannot fit fails before requesting compressed data.
* The native AFP browser preview shares 20,000,000 bytes between retained
  glyph path strings, JPEG strings and shared photo slots. Exhaustion
  disables additional caching while preserving inline rendering.
* Array headers, spare capacity, decoder workspaces, source resources,
  font tables, parser and browser heaps and caller-retained output are
  outside these payload estimates. Existing PDF limits remain separate.

## Regression check

Build both TeaVM outputs and generate the AFP gallery with tools/teavm/samples.py.
With Playwright, Pillow, Chromium and Ghostscript installed run from AFP:

```sh
CHROME_BIN=/path/to/chromium python integration/check-svg.py ../JavaPostScript/target/browser
```

The check compares JS and Wasm canvas pixels on two PostScript pages and
both AFP travel tickets. It verifies both embedded AFP images against
the source PNG, plus placement probes. This is not a full AFP printer
comparison. On Chromium 138 the two PostScript fixtures rendered at
600 dpi with 0% and 0.04343% mean RGB error against Ghostscript. The
corresponding relative ink errors were 0% and 0.24190%. The four JS
outputs matched their Wasm counterparts pixel for pixel. These checks
are separate from the historical raster corpus.

## Additional channels

Build the optional input modules independently from the AFP checkout.
They resolve the shared libraries with Maven. XML and PDFBox processing
remain outside the portable core.

```sh
mvn -B -f pdf-input/pom.xml clean verify
mvn -B -f pcl-input/pom.xml clean verify
```

```java
var memory = new MemoryBudget(256L << 20);
var input = new io.github.carstenartur.document.input.pdf.PdfSource(bytes, 600, 200, memory);
var svg = new SvgTarget(memory, (number, page) -> store(number, page));
DocumentJob.run(input, svg, DocumentJob.Limits.DEFAULT);
```

The pdf-input module uses Apache PDFBox 3.0.8. PdfSource borrows immutable
input bytes and renders one RGB surface per page at the requested resolution.
The crop box and rotation determine its dimensions. Page replay sends horizontal
strips into the chosen target. An SVG will contain embedded pictures. There is
no preservation of PDF paths, tagged order, annotations as interactive objects
or signatures. Encrypted documents and nonstandard user units are rejected.
PDFBox's own parsing, decompression, resource caches and text processing sit
outside MemoryBudget. Use a resource-limited process for untrusted input.
Large pages can exceed the output target's separate limits.

```java
var input = new io.github.carstenartur.document.pcl.PclTextSource("\033EHello\r\nWorld\r\f");
var reflow = new io.github.carstenartur.document.fo.FoTarget(writer, true);
DocumentJob.run(input, reflow, DocumentJob.Limits.DEFAULT);
```

pcl-input is an experimental ASCII text profile with an explicit Letter
device, 80 columns, 63 lines, CR, LF, FF and boundary reset. It rejects
other controls, graphics commands, automatic wrapping and font selection.
Overprinting has no unambiguous logical text. Form feed retains the column.

Page.structure() offers immutable nodes, page-local IDs, provenance and an
order declaration. The AFP adapter exposes resolved text in source order.
SemanticNode.portable() separately maps logical roles from AFP events.
PostScript maps supported encoded text runs. PDF exposes mapped glyphs before
layout inference. No adapter claims verified reading order from paint order.
The FO target emits reflowable A4 text. It accepts known reading order by
default. Set the second argument to true only to allow source order.
Unsupported roles, missing content and invalid XML characters fail the job.
Discard partial output on failure. The target does not infer paragraphs,
tables or spaces from drawing coordinates.

UnicodeCmap charges a block directory and populated blocks to a supplied
MemoryBudget. Close retained maps after use. Fax and portable JPEG decoders
reserve sample and scratch storage during decoding. The JPEG table allowance
is an estimate. Callers account for returned arrays after the decoder returns.
The budget describes participating payloads and excludes VM overhead.
