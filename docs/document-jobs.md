# Portable document jobs

Use the paired `dev/portable-svg` source builds of AFP and JavaPostScript.
The optional thin build uses the local reactor version
`io.github.carstenartur:document-core:0.1.0-alpha.2-SNAPSHOT`. The two
standalone builds bundle identical Java sources. Do not mix the two
standalone JARs on one classpath.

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

With either source use the same PDF sink. Supply trusted font bytes for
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

Use the paired dev/portable-svg builds. A fresh standalone SVG document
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
