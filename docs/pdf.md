# Native PDF and PDF/A-2b export

[Documentation](README.md) · [Java guide](user-guide.md) · [Browser viewer](browser-rendering.md) · [Document jobs](document-jobs.md) · [PDF/X-4 and PDF/VT-1](production-pdf.md)

The JVM and the TeaVM worker use the same PDF 1.7 writer. Both render
resolved AFP pages directly. The [second alpha](releases/0.1.0-alpha.2.md)
includes PDF output. Use the current source for the sample generator,
the Poppler smoke test and named-font arguments below.

**Need original CMYK separations?** Use the [JVM press exporter](production-pdf.md#export-pdfx-4)
with the source printing condition. It produces PDF 1.6 for PDF/X-4 or
[PDF/VT-1](production-pdf.md#export-pdfvt-1). The ordinary PDF and PDF/A-2b
examples below use display colours. A CMYK preview profile and an sRGB
output intent serve different purposes.

| Goal | Start here |
| --- | --- |
| Verify the toolchain with a generated input | [Try AFP to PDF](#try-afp-to-pdf) |
| Convert your own job or create PDF/A-2b | [Export on the JVM](#export-on-the-jvm) |
| Carry selected AFP attributes into a PDF | [Opt in to metadata](#opt-in-to-metadata) |
| Save a local document from the viewer | [Export in the browser](#export-in-the-browser) |
| Create one PDF per recipient | [Check the ranges](cookbook.md#check-recipient-ranges) · [Split and verify the manifests](production.md#separate-recipients) |
| Check a press file | [Independent file checks](production-pdf.md#check-the-finished-file) · [Plate comparison](../tools/press-check/plates.md) |
| Understand fidelity and limits | [Rendering decisions](#reuse-decisions) · [Recorded validation](#local-evidence-26-december-2026) |

## Try AFP to PDF

The [standalone Java example](../tools/AfpPdf.java) reads a local AFP
stream and writes a PDF page by page. It uses this project's reader and
writer. No separate AFP library or print service is required.

Use JDK 25, Maven 3.9+ and a POSIX shell in the repository root. Set
`TTF` to a trusted static TrueType font with Latin glyphs that you have
permission to embed in full. The PDF will include the font when used.
The [smoke test](../examples/check-afp-pdf.sh) also needs Poppler's
`pdfinfo` and `pdftotext` commands.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
TTF=/path/to/your/embeddable.ttf
sh examples/check-afp-pdf.sh "$TTF"
```

The check generates a [synthetic IBM500 document](../examples/RenderAfp.java)
from the project's MIT-licensed example, converts it and independently
checks for exactly one page containing the searchable text **Hello, AFP!**
A successful run prints `PASS` and the PDF path. Open it to inspect the
layout. Each run keeps its own directory under `target/`. No AFP file or
font is downloaded by the example. This check covers ordinary PDF only.

## Export on the JVM

After the build above, use your own trusted, self-contained AFP file.
Only the optional PDF/A-2b validation command needs veraPDF.

```sh
AFP_CP="target/classes:$(cat target/classpath.txt)"
java -cp "$AFP_CP" tools/AfpPdf.java input.afp output.pdf "$TTF"
java -cp "$AFP_CP" tools/AfpPdf.java input.afp archive.pdf "$TTF" 2b
verapdf --format text -f 2b archive.pdf
```

For a print stream that references external coded fonts, append one
`--font NAME=CHARSET` per missing font, for example `--font MYFONT=Big5`.
Use the mapping from the job's font library. Each supplied name selects a
Java decoder with approximate 10 pt metrics. All text still uses the one
embeddable TrueType file, which must cover the decoded characters.
The [Docling adapter](../tools/docling/README.md) accepts the same mappings.

This example uses IBM500 with a 10 pt monospaced fallback, 0.4 pt GOCA
normal width for FOP, an eight-million segment budget and a 512 MiB PDF
limit. It stages output in the destination directory and refuses to replace
an existing file. Applications should choose the correct reader options for
their print job. For jobs with external resources, replace
`AfpResourceLibrary.EMPTY` in the example with a [resource library](user-guide.md#supply-an-afp-resource-library)
and check the font mappings and code page. With a configured reader,
input, output and optional font bytes, the Java API needs three calls.

```java
var pdf = new io.github.carstenartur.document.pdf.PdfDocument(output, fontBytes);
reader.read(input, io.github.carstenartur.afp.render.PageRenderer.to(pdf));
pdf.finish();
```

The caller owns both streams. Always discard incomplete output after an
exception. For archival output use the five-argument constructor with a
trusted sRGB profile, a fresh random 16-byte file identifier and the byte
limit. The example uses the JDK sRGB profile.

### Opt in to metadata

The JVM example omits AFP attributes by default. PDF/A-2b still includes
its required XMP identification. Use `--metadata` to place decoded tags
and index data in the PDF's document-level XMP description. Recipients
can inspect this text even when the pages contain no visible reference
to it. Review which values may leave your environment.

```sh
java -cp "$AFP_CP" tools/AfpPdf.java input.afp tagged.pdf "$TTF" --metadata
java -cp "$AFP_CP" tools/AfpPdf.java input.afp tagged-archive.pdf "$TTF" 2b \
    --metadata --nop-profile archive.properties
pdfinfo -meta tagged-archive.pdf
verapdf --format text -f 2b tagged-archive.pdf
```

The second command also decodes NOP fields with one explicitly selected
profile. For example, a UTF-8 properties file for page-group records
such as `ARCHIVE|id=123;type=notice` could contain

```properties
name=Archive
format=pairs
encoding=UTF-8
scope=PAGE_GROUP
signature=ARCHIVE|
```

The example reads the same local file twice, first for metadata and then
for pages. Keep the input unchanged during conversion. It embeds the
ordered JSON array once in `dc:description`, as the `x-default` alternative.
The metadata pass uses compatible inspection with IBM500 as the fallback
character set. Opaque bytes stay out of the PDF description. The maximum
JSON length is 1,048,576 UTF-16 code units. An over-limit export fails
without installing a partial PDF.

The six-argument `PdfDocument` constructor accepts a plain XML-compatible
description as its final argument. The writer handles XML escaping.

## Export in the browser

Build the [local viewer](browser-rendering.md#local-pdf-download), open a file
and expand **Export PDF**. Choose **PDF** on a document or group in
**Contents** to select a branch with numbered bookmarks. The export panel
also offers the current page or the whole file. Add a trusted sRGB ICC
display profile for archive mode. The full font is included if used.

```js
const doc = await openAfp(file)
try {
  const blob = await doc.pdf({
    first: 1, last: doc.pageCount,
    bookmarks: [{title: 'Start', page: 1}],
    font: new Uint8Array(await fontFile.arrayBuffer()),
    srgbProfile: new Uint8Array(await iccFile.arrayBuffer())
  })
  // Save the application/pdf Blob locally.
} finally {
  doc.close()
}
```

Omit srgbProfile for ordinary PDF. The worker emits chunks into a Blob
with a 128 MiB document limit. Final output still occupies browser storage.
Closing the handle cancels the worker. Large jobs can be split by page range.
Font and profile inputs are limited to 16 MiB each. Use only trusted host
files. The portable core checks the ICC header, size and RGB display class.
It does not establish that the color transform is sRGB. An independent
validator and visual review remain essential.

### Bookmark destinations

Supply bookmarks in preorder. Depth zero is the default. Increase depth
by at most one per entry. Page numbers start at one **in the exported
PDF**. When exporting AFP pages 101–200, a link to AFP page 105 targets
PDF page 5. Only local page destinations are supported.

On the JVM, call `pdf.bookmark(0, "Batch", 1)` and
`pdf.bookmark(1, "Details", 5)` on a `PdfDocument` before finishing it.
The writer checks targets against the final page count. Discard partial
output on failure. The limit is 100,000 entries at depth 0–65, with 256
UTF-16 units per title and 4,194,304 overall. Treat titles supplied by
your application as visible to every recipient.

## Reuse decisions

For the optional PostScript comparison, use [compatible Document Core artifacts](document-core.md#building-the-consumers).
The [integration example](../tools/PostScriptPage.java) uses the PostScriptPage bridge.
The AFP examples do not require JavaPostScript.

| Component | Decision and evidence |
|---|---|
| Page model | A format-neutral Page replays operations into Canvas and Pen. DocumentPage borrows existing AFP marks. No second display list or AFP parser dependency is needed. |
| JavaPostScript GraphicsModel | The optional PostScriptPage bridge consumes the real interpreter's paths, clip chain, affine stroke matrix and dash settings. It flips the page axis once and converts strokes back to local coordinates. |
| PdfRenderer | Both PdfRenderer and PdfDocument delegate object allocation, byte limits, streams, catalog, page tree, xref and trailer to PdfObjects. |
| PdfArchive | Reused XMP identification, sRGB output intent and file-ID layout. Filesystem staging, entropy and profile selection stay with the host. AWT color conversion stays outside the portable core. |
| Fonts | Existing font interpreters retain shaping and outline generation. Live simple text uses one host TrueType with the shared UnicodeCmap decoder, CIDToGIDMap, advances and ToUnicode. Existing paths have no reliable reverse text mapping. |
| Images and resources | The page contract accepts ARGB and compressed JPEG suppliers. RGB or gray 8-bit JPEG data is preserved. ARGB uses RGB and optional soft masks. Up to 256 JPEG identities and 2,048 filled symbols with 100,000 total segments are cached per output. |
| Specialized output | Keep PostScript shadings, plates, halftones, duplex preferences and native raster semantics in JavaPostScript. The portable vector bridge explicitly rejects unsupported marks. |

The portable package compiles with java.base and has an architecture test
against dependencies on AFP, PostScript, AWT, ImageIO or TeaVM bindings.
The [third alpha](releases/0.1.0-alpha.3.md#compatibility-and-verification)
keeps earlier constructor forms for records extended with process colour
data. Check Java record patterns when upgrading. Resource selection and
interpreter state stay in the adapters. Each PDF page gets its own media
box, content and resource dictionary. Object offsets and page IDs grow
with the number of objects. The writer limits output to 500,000 objects,
page dimensions to 1–14,400 pt and page content to about 16 MiB.

Opaque sRGB gradients with PAD extension use axial or radial PDF shading.
Intermediate stops use a stitching function. Clipping and the gradient
transform are local to the fill, so a separate outline keeps its original
geometry. Repeat and reflect modes, patterned paints, translucent vector paint,
unresolved embedded live fonts, missing glyphs and unresolved SVG images
fail explicitly. A single fallback cannot recreate arbitrary font families,
kerning, complex Unicode shaping or vertical text. The PDF is untagged.
A valid PDF/A-2b result alone cannot establish AFP fidelity or accessibility.

## Reproduction

These commands describe the historical measurement below. Use only inputs
you are permitted to test and keep the output private. Set `corpus` to
the directory containing the [external inputs](external-afp-corpus.md).
The tools also require the packaged viewer, Python with Playwright, NumPy and
PyMuPDF, a Chromium executable in `CHROME_BIN` and veraPDF CLI.
Set `ICC` to the verified display profile and `PS_CP` to
JavaPostScript's compiled classes. Create fresh output directories.

```sh
mkdir -p target/pdf-java target/pdf-web target/pdf-ps
for name in 'fillet.AFP' '_provini.afp' '_provini (1).afp'; do
  java -Xmx256m -cp "$AFP_CP" tools/AfpPdf.java "$corpus/$name" "target/pdf-java/$name.pdf" "$TTF" 2b
done
python3 tools/teavm/export_pdf.py target/pdf-web "$TTF" "$ICC" \
  "$corpus/fillet.AFP" "$corpus/_provini.afp" "$corpus/_provini (1).afp"
python3 tools/teavm/check_pdf.py verapdf target/pdf-java target/pdf-web
python3 tools/teavm/check_pdf_reference.py "$corpus" target/pdf-java
python3 tools/teavm/test_pdf_viewer.py "$TTF" "$ICC" verapdf
java -cp "$AFP_CP:$PS_CP" tools/PostScriptPage.java "$ICC" target/pdf-ps
python3 tools/teavm/check_pdf.py verapdf target/pdf-ps/native.pdf target/pdf-ps/bridge.pdf
java -Xmx256m -cp "$AFP_CP" tools/MeasurePdf.java "$corpus/_provini.afp" "$ICC" "$TTF"
```

## Local evidence, 26 December 2026

JDK 25, DejaVu Sans Mono, the JDK sRGB display profile and veraPDF CLI
1.30.4 were used. Both the native and bridged JavaPostScript archive
passed validation. The two synthetic pages (filled rectangle and
transformed, clipped dashed curve) had identical 96 dpi gray pixels
between writers. Both ordinary PDF and PDF/A downloads from the local
AFP viewer preserved searchable ticket text and page count. The archive
download passed validation.

| AFP input | Pages | Java and Chromium archive checks | Identical Java/browser pages at 96 dpi | Median PDF/xAFP ink IoU |
|---|---:|---|---:|---:|
| fillet.AFP | 5 | Both passed | 5 | 0.9443 |
| _provini.afp | 136 | Both passed | 136 | 0.7585 |
| _provini (1).afp | 152 | Both passed | 152 | 0.7832 |
| FOP vector job | 2,048 | Both passed | 2,048 | No xAFP baseline |

PyMuPDF rendered each page in grayscale. Java/browser agreement measures
portability of the same writer. Independent xAFP images are available for
only 35 pages. The PDF probe uses a 96 dpi pixel grid cropped to the
rounded page dimensions and the existing ink threshold of 192. Raster
sampling and fractional page sizes affect overlap. A passing PDF/A check
does not imply a match to a physical print.

Using Form XObjects for recurring outlines reduced the two larger JVM
files from 63,121,508 to 5,543,905 bytes and from 226,264,323 to 12,465,006
bytes. Ink masks were unchanged on all 293 pages. Minor antialiasing
differences occurred on 14 pages before thresholding.

### Timing and memory

The JVM probe alternates PDF/A and SVG in ABBA order with the same reader,
input and 256 MiB heap. Both write to a discard stream. Values below are
medians of three timed iterations per format after dropping each format's
first iteration. Allocations are cumulative main-thread bytes from
ThreadMXBean. They exclude native memory. These short runs include JIT
effects and are not release thresholds.

| Input | PDF/A seconds | SVG seconds | PDF/A allocated MiB | SVG allocated MiB |
|---|---:|---:|---:|---:|
| 136 pages | 0.115 | 0.138 | 183.6 | 331.2 |
| 152 pages | 0.194 | 0.261 | 427.8 | 554.2 |
| 2,048 pages | 0.164 | 0.201 | 203.5 | 192.6 |

A separate Chromium run of export_pdf.py including browser startup,
indexing, download and PDF reopening took 7.27, 10.81 and 7.28 seconds,
respectively. Peak summed child RSS sampled every 100 ms was 606, 637
and 541 MiB. Shared mappings can be counted more than once. Some other
local tests were still completing during the first two runs. These are
different workloads from the JVM probe.

### Large job and validation memory

The 20,480-page FOP job from the [corpus guide](external-afp-corpus.md)
exported with a 128 MiB JVM heap and the example's explicit segment
budget. The Chromium process initially crashed with concurrent validation.
An isolated browser run completed in about 52 seconds with about 677 MiB
peak summed child RSS (one-second sampling). Both files were 87,778,023
bytes. A byte comparison found only the fresh trailer identifiers differed.

veraPDF ran out of heap at 512 MiB on each large file. Both passed
PDF/A-2b validation with the following separate validator setting.

```sh
JAVA_OPTS="-Xmx1536m -XX:+UseSerialGC" verapdf --format text -f 2b big20.afp.pdf
```

This is a tested configuration, not a minimum or an assurance for
arbitrary production print streams. The 20,480-page comparison checks
serialization and validation. Pixel comparisons in the table above cover
the separate 2,048-page job and the three xAFP documents.
