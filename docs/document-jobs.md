# Portable document jobs

Use the paired `dev/shared-jobs` source builds of AFP and JavaPostScript.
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
