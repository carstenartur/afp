# Preview AFP and PPML locally

Open an AFP print stream in a browser, inspect individual pages and export
selected output. The browser reads the selected document and resources
locally. A worker checks the field sequence, builds a page index and renders
one page at a time. Individual pages can still fail after indexing.

The [PPML gallery example](https://carstenartur.github.io/afp/?sample=muster)
uses a separate XML and ZIP reader on the main thread. The hosted
gallery and a local build from `main` include PPML. The third alpha
includes the AFP examples only.

[Open the gallery](https://carstenartur.github.io/afp/) · [Open the viewer](https://carstenartur.github.io/afp/viewer.html) · [Use the npm module](npm.md) · [Compare runtimes](compatibility.md#input-and-inspection) · [Java user guide](user-guide.md)

| Goal | Start here |
| --- | --- |
| Test a document in the browser | [Gallery and viewer](#afp-gallery) |
| Check a PPML recipient | [Switch documents in the gallery](#ppml-gallery) or [open a package in the viewer](ppml.md#open-a-local-job) |
| Jump to a document or page group | [Use the optional contents panel](#navigate-a-print-job) |
| Find words on a page | [Search decoded page text](#search-page-text) |
| Inspect the source of a page | [Follow the preview](field-inspection.md#follow-the-preview), [read tags](metadata-tags.md) or [search private NOPs](nop-profiles.md#search-private-nops-in-the-browser) |
| Diagnose an AFP writer | [Run checks and inspect a byte](validator.md#find-the-byte-in-the-browser) |
| Compare revisions | [View pixel, text and field changes](compare-viewer.md) |
| Save one group as a PDF | [Select a branch in Contents](#local-pdf-download) |
| Embed the renderer in an application | [Install the package](npm.md#install-from-npm), [show one page](npm.md#show-one-page) or [use TypeScript](npm.md#use-typescript) |
| Host the viewer yourself | [Build the viewer](#build-the-viewer) |
| Resolve missing resources or wrong characters | [Resource files](#external-afp-resources) and [mixed EBCDIC](#mixed-foca-text) |
| Display many pages without retaining every result | [Long documents and shared photos](#long-documents-and-shared-photos) |
| Save output | [PDF](#local-pdf-download), [print SVG](#print-compatibility) or [raster output](#raster-output) |
| Assess compatibility | [Supported inputs and limits](#supported-preview-profile) and [JVM color comparison](#cmyk-conversion-and-jvm-comparison) |
| Reproduce the checks | [Test and package](#test-and-package) and [ICC regression](#manual-icc-regression-on-macos) |

> **Version scope.** This guide describes the repository build. The
> [0.1.0-alpha.2 release](releases/0.1.0-alpha.2.md) supports local preview
> and PDF export. Its npm archive predates the `cmykProfile` input option
> and Little CMS modules. The [0.1.0-alpha.3 release](releases/0.1.0-alpha.3.md) includes both,
> plus `text()`, `pageRange()` and PDF bookmarks. The [npm comparison](npm.md#choose-a-version)
> distinguishes the module from the full viewer and its inspection tools.

## AFP gallery

[Try the gallery](https://carstenartur.github.io/afp/) without installing
anything. The interface uses German labels. The gallery renders each
page from its print data. The four thumbnails serve as selectors.

| Sample | What to try |
| --- | --- |
| [Fahrkarte](https://carstenartur.github.io/afp/?sample=reise) | Switch between the two pages of a return ticket and zoom in. |
| [Museumsprogramm](https://carstenartur.github.io/afp/?sample=stadt) | Download the one-page AFP and reopen it in the viewer. |
| [Messreihe](https://carstenartur.github.io/afp/?sample=meer) | Enter `1000` and press Enter to jump to the last page. |
| [Seriendruck](https://carstenartur.github.io/afp/?sample=muster) | Switch from the first PPML document to the second. |

Select **Eigene Datei öffnen** or drop one file on the gallery. Files
ending in `.zip`, `.xml` or `.ppml` go to the PPML reader. Other names
go to the AFP reader, including files without extensions from iPadOS.
The gallery loads static assets and generated examples. Your own file
stays in this tab.

For external resources, mixed EBCDIC text, a CMYK profile or PDF export,
use the [full viewer](https://carstenartur.github.io/afp/viewer.html).
Select resource files and options **before** choosing the document.
**Previous**, **Next** and **Go** read one page from the index. **Close**
releases the worker, fonts and temporary image URLs.

The **Viewer guide** link and the help links inside individual panels
open a separate tab. Your document stays open. For example, open **Validate
document** and choose **Trace a finding** to look up offsets and references.
The help links contain only fixed documentation locations. The downloaded
viewer opens the hosted guide when you follow a help link. Its rendering
and inspection tools still work offline.

### PPML gallery

Choose **Seriendruck**. The first recipient has two pages. Select
**Dokument → 2** to start the second recipient on page 3. Step back to
page 2 and watch the selector return to the first recipient. Choose
**ZIP** to download the complete job. Reopen it without extracting it.
Only AFP pages offer the gallery's SVG download.

For private jobs, use a self-contained XML manifest or a single ZIP
with JPEG and PNG resources. The [full viewer](ppml.md#open-a-local-job)
also accepts a loose manifest and sibling image files together. For
conversion or other supported media, see [JVM output](ppml.md#convert-a-job).

### Run a downloaded viewer

Extract the demo ZIP from a [GitHub release](https://github.com/carstenartur/afp/releases)
or the **afp-demo** artifact from a successful
[Browser preview run](https://github.com/carstenartur/afp/actions/workflows/browser.yml).
In the extracted directory, run `python3 start_demo.py`. The launcher
serves files on loopback and opens the gallery. Stop it with Ctrl+C.
Direct `file:` URLs cannot start the module worker. The npm package
contains the rendering API and omits the sample UI and documents.

## Navigate a print job

[Open the 1,000-page example with Contents](https://carstenartur.github.io/afp/viewer.html?sample=meer).
The ten groups come from the AFP file. Choose **Group 2** to view page
101, or use **+** to expand the group without moving. Try entering `1000`
in the search box. Choose the result and then **Locate page** to see it
in context.

For your own file, choose **Open AFP file** and then **Contents**.
The panel opens beside the page on wide screens and above it on narrow
screens. Closing it leaves the current page open.

| Task | Action |
| --- | --- |
| Find a document or group | Search for `Document 2` or `Group 3`. Select the entry to jump to its first page. Empty groups have no jump target. |
| Find a page in a batch | Enter a file page number. Numbers count from one across all documents. The panel also shows the page within its document. |
| Search metadata | Enable **Show names and tags**. In the example, search for `Block 09` or `0801 bis 0900`. Valid file page numbers take priority over numeric labels. |
| Search a producer's private fields | Select a local [NOP profile](nop-profiles.md#search-private-nops-in-the-browser). Use the exact field names and signature agreed with the producer. |
| Compare the page with its source | Turn on [Follow preview page](field-inspection.md#follow-the-preview) in the inspector. Selecting a search hit or navigating the outline also changes the list of fields. |
| Follow a problem | Run [Validate document](validator.md) and enable **Only entries with validation findings**. Select a count to open the first error or warning in that branch. Use **Inspect byte** to reveal local bytes. |

The panel indexes explicit document, named-group and page boundaries
(BDT, BNG and BPG). It does not infer headings from font size or guess
reading order. Use **Search page text** for printed words. The ordinary page controls
remain available without an outline. Page jumps are disabled when the
preview index is unavailable or page counts disagree. A damaged field
boundary stops the outline scan. The [field inspector](field-inspection.md)
remains independent.

**Names and metadata are private by default.** Opting in enables an IBM500
or UTF-8 preview of names, inline TLE attributes and locally verified IEL
labels. Attributes stay on their source group or page. The viewer checks
each index offset relative to the following document's BDT against the
observed page or group boundary. It skips unresolved or external references.
It never follows a link from the input. Reading private NOPs requires a
separate profile, which is cleared when you close Contents. See
[logical tags and indexes](metadata-tags.md) for additional JVM encodings
and inheritance rules.

Opening the panel starts one extra scan in a dedicated worker. Changing
the metadata setting rebuilds the outline and clears the query. Closing
the panel stops the worker and discards decoded labels. The UI displays
up to 60 entries at a time. The index accepts up to 100,000 pages,
200,000 entries, 64 nested groups and four million fields within a file
smaller than 2 GiB. Optional labels share a budget of 1,048,576 UTF-16
code units with at most 16 tags per entry. A notice identifies omitted
metadata. The viewer can still render the document if this optional scan
fails.

## Search page text

Open [the measurement series](https://carstenartur.github.io/afp/viewer.html?sample=meer),
expand **Search page text** and enter `0101 / 1000`. Press Enter and
select the hit to open page 101. **Locate page** shows its group in Contents.
The search ignores case, soft hyphens and differences in whitespace.
Use **Stop** to keep the matches found so far. Editing the query or
closing the search clears the results.

The worker reads pages in sequence without retaining all page texts or
building an SVG per hit. Results show the first matching excerpt on each
page, up to 50 at a time. Moving between result batches rereads the
relevant pages. A skipped page is reported separately from a page without
a match. Pages with more than 1,048,576 UTF-16 code units of extracted
text are skipped.

The search uses resolved text runs and mapped FOCA glyph labels in paint
order. This order may differ from reading order in columns or bidirectional
layouts. A word split across runs may require a shorter query. Images and
unmapped outlines require separate OCR. NOPs and tags are outside this
search. Page text may still contain private or visually obscured data.

## Build the viewer

From the repository root on Linux, use JDK 25, Maven, Python 3, Bash,
GNU sed, sha256sum, tar and curl. The build downloads pinned source archives
for the WebAssembly components and verifies their checksums.

```sh
python3 -m venv target/preview-venv
. target/preview-venv/bin/activate
python3 -m pip install ziglang==0.14.1
bash tools/teavm/build.sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory target/viewer
```

Open the [local viewer](http://127.0.0.1:8080/) or
[local gallery](http://127.0.0.1:8080/demo.html). The source build keeps
the viewer at `index.html`. The [Pages staging script](../tools/teavm/pages.py)
puts the gallery at the public site root and moves the viewer to `viewer.html`.
The [PPML generator](../tools/teavm/PpmlSample.java) runs on the build
JVM. It writes the sample and its thumbnail into the viewer directory.
The generator and the examples stay outside the npm package.

### Embed the viewer in a site

Follow the [complete HTML example](../tools/teavm/npm/README.md#display-the-first-page).
For local builds, import `openAfp` from the generated `index.mjs`.
Serve the modules and WebAssembly binaries together over HTTPS or loopback.
The default runtime tries Wasm GC first and falls back to JavaScript on
initialization failure. Both runtimes use the WebAssembly font module.
Select `runtime: "js"` or `runtime: "wasm"` to require one engine and
inspect `doc.runtime` to see which loaded. All page numbers start at one.

| Symptom | Check |
| --- | --- |
| Worker fails to start | Serve module workers over HTTP on loopback or HTTPS. Check relative asset URLs, the `application/wasm` MIME type and the site's content security policy. |
| A page fails after indexing | Check the selected page's font, overlay, image and drawing requirements. A successful index only confirms the supported field structure. |
| Export rejects a page that displays correctly | Live embedded text can depend on private browser fonts. See the [print SVG restrictions](#print-compatibility) and [PDF guide](pdf.md). |
| Printed colors differ from the preview | Check the input CMYK profile separately from the PDF/A sRGB output intent. The [measured baseline](#measured-baseline) covers digital sRGB. |

## External AFP resources

In the viewer expand **External AFP resources** before selecting the document.
Choose up to 64 local files totaling 32 million bytes. The picker applies
to a single document. Supply complete resource groups, named resources,
overlays, page segments, standalone form maps or supported FOCA objects.
The worker never fetches a resource by name.

```js
const doc = await openAfp(documentFile, {resources: [groupFile, segmentFile]})
try {
  const xml = await doc.printSvg(1)
  await saveSvg(xml)
} finally {
  doc.close()
}
```

Here `saveSvg` is an application callback. For a live preview, keep the
handle open while displaying the result of `doc.page(1)`.

### GOCA line width

For AFP generated with Apache FOP's default line width correction of 2.5,
use `openAfp(file, {gocaNormalWidthPt: 0.4})` or enter 0.4 under GOCA line
width before opening the document. Zero or omission selects one graphics
unit. Positive fallback values range from 0.05 to 3276.75 points. An explicit
positive normal line width in the graphics descriptor takes precedence.

GOCA supports rotated areas, fit, fill and trim mappings, device-font
IBM500 text, markers, bilevel images, standard hatch and dot patterns,
single-image bilevel tiles and [selected RGB and CMYK gradients](user-guide.md#graphics-coverage).
The display uses approximate RGB for GOCA device CMYK. The optional
[ICC input profile](#cmyk-conversion-and-jvm-comparison) applies only to
supported tiled CMYK JPEG data. The worker scopes
SVG clip, pattern and gradient identifiers separately for every displayed
page. Other GOCA font mappings and full-color custom patterns are not
supported in this preview.

### Repeated outlines

On pages with at least 64 marks, identical positioned path objects without
clips or complex fills share an SVG definition. A local `use` carries the
placement and accessible label. Each imported page receives its own ID
prefix. Print serialization converts these references to SVG 1.1 XLink.
When inspecting page contents, count visible placements separately from
the paths in `defs`. The interpreter still charges each placement against
the outline budget.

## Mixed FOCA text

When a print stream retains EBCDIC shift controls inside TRN, identify the two local font IDs from the page MCF. Enter them under **Mixed EBCDIC text** before choosing the file or pass the pairs to the module.

```js
const preview = await openAfp(file, {
  mixedFonts: [{singleByte: 2, doubleByte: 3}]
})
```

This example starts with local font 2. Shift-out (0x0E) selects 3 and shift-in (0x0F) restores 2. The shift state lasts across adjacent TRN and PTX fields in a presentation text object. A two-byte character can span adjacent TRNs. Finish the pair before another control and shift back before a font change or the end of the object. Unconfigured fonts treat both bytes as ordinary data. Explicit SCFL changes between fixed-width faces continue to work without options.

CPI formats 0xFE and 0xFF supply optional Unicode labels. Visible glyph groups use escaped SVG aria-label values. This preserves the original font geometry and the order of combining and supplementary characters. Missing mappings, explicitly empty sequences and labels containing XML-incompatible characters produce no label. The optional CPC default applies to absent entries only.

## Long documents and shared photos

The index stores two 32-bit integers per page in a growing array, capped
at 800,000 bytes for the offsets of 100,000 pages. This excludes the
parser, other resources and temporary copies during growth. After a seek
the worker reads the requested range in chunks of at most
256 KiB. For adjacent requests it reads ahead and retains one 256 KiB
window. It only parses the selected page. Repeated SVG path definitions
can reuse serialized geometry across pages in the worker, capped at
2,048 entries and two million path characters per document. Each page
still contains its own definitions. Each handle dispatches one page at a time
and waits for the main thread to build the SVG before dispatching another.

The bundled viewers enable `sharedPhotos: true`. The library defaults to
embedded images for existing integrations. Shared mode needs `blob:` in
the page's `img-src` content security policy in addition to `data:`. Each
eligible JPEG is registered once per document as a Blob. Only numeric
slots pass through the generated SVG. The preview resolves these slots
to its own object URLs, retaining an image per slot across page changes.
The limit is 256 slots and eight million compressed bytes. Additional
images stay inline. Call `close()` or abort the supplied signal to revoke
URLs. A shared live page depends on its open handle. Use `printSvg()` for
a standalone copy.

For sequential consumers, `pages(first, last)` is an asynchronous iterator
over an inclusive one-based range. Both bounds are optional. A new page
is requested only on demand. Breaking the loop leaves random access
available. Avoid collecting all SVGs in an array or requesting every page
with Promise.all as this retains the results in application memory.

## Local PDF download

Expand **Export PDF** for the whole file or current page. For a document
or a group, choose **PDF** next to its name in **Contents**. Confirm the
inclusive file page range in the export panel and choose **Download PDF**.
For example, Group 2 exports pages 101–200 as a 100-page PDF. The selection
stays fixed if you turn the page. A different file resets it.

The branch shortcut enables bookmarks for that branch and its nested
groups. The all-pages option can include the complete hierarchy. Empty
groups are omitted. Only document and group numbers are used in titles.
Names, tags and NOP values are excluded. Bookmarks require a successful
structural scan. Disable them to export without that extra scan.

Choose a trusted static TrueType fallback for live text. A local
sRGB ICC profile enables experimental PDF/A-2b. See [PDF output](pdf.md)
for API examples, restrictions, independent validation and performance.
A preview profile does not preserve the source plates in a downloaded PDF.
For [CMYK print exchange](production-pdf.md#which-separations-survive), use
the JVM exporter on the original AFP.

## Print compatibility

Use `await preview.printSvg(1)` for a serialized page with SVG 1.1 image references. Ordinary paths and solid layers remain vector. Complex COLR paints use a worker canvas with explicit premultiplied stop interpolation, transformed clip paths and isolated composites. The renderer samples four times per point up to 1024 pixels per em. Limits include four million raster pixels per page, 32 million pixel-by-paint operations per page and eight million temporary surface pixels per glyph. Live embedded text causes an error to avoid silently substituting private fonts. Generic text still depends on installed fonts.

See [Test and package](#test-and-package) for the independent converter checks.

## Raster output

This example takes a File and an asynchronous consumer. It assumes
US Letter media at 600 dpi. Derive the dimensions from the page size
for other inputs. Consume each strip before requesting the next one.

```js
import {openAfp} from './index.mjs'

async function renderLetter(file, consume) {
  const doc = await openAfp(file)
  try {
    for await (const {top, image} of doc.rasterBands(1, 5100, 6600, 128)) {
      await consume(top, image)
    }
  } finally {
    doc.close()
  }
}
```

`raster()` returns ImageData for at most four million pixels and can fall
back to print SVG unless strict mode is set. `rasterBands()` uses the
shared renderer without that fallback. The page limit is 64 million pixels,
each dimension is at most 16,384, and a strip must fit four million pixels.
Use the browser limits even when the [JVM band renderer](document-core.md#high-resolution-replay)
accepts a larger page. Discard partial output if a strip fails. `rasterFile(1, 5100, 6600, "png")`
returns a Blob. Selecting `"pdf"` embeds the raster as an image. Use
[doc.pdf](pdf.md) for native PDF and optional PDF/A-2b.

## Supported preview profile

| Input | Browser behavior |
| --- | --- |
| Embedded TrueType or OpenType | Shared BRS, BOC and MDR parsing. Named TTC/OTC members are relocated in memory and linked families form a fallback list. The worker measures with OffscreenCanvas. The browser shapes SVG text with the matching FontFace. |
| Unicode | UTF-16BE TRN for mapped fonts and horizontal and vertical UCT with automatic, LTR or RTL direction. Compatible UCT controls are joined across PTX fields. Runs retain combining marks and contextual shaping. Paragraph continuation, NFC selection, alternate RTL positions, suppressed advances and orthogonal MDR rotations are supported. |
| Legacy text | Single-byte, double-byte and explicitly paired mixed FOCA raster and Type 1 PFB fonts use embedded code pages, coded font aliases, original masks and advances. Unmapped text uses IBM500, 10 pt monospace and a six-point advance. |
| Images | Inline and print-file IOCA resources with row-aligned bilevel, gray or RGB samples, JPEG and MSB-first CCITT Group 3 (1D or mixed) and Group 4 strips. Tiled CMYK JPEG bands accept an optional [input profile](#cmyk-conversion-and-jvm-comparison). IOB placement uses the same geometry as the JVM. |
| Graphics and barcodes | [GOCA display](#goca-line-width) with selected fills, paths and gradients. [Data Matrix, Code 128, QR and PDF417](production-sheets.md#barcode-profile) use the shared page interpreter. |
| Navigation | Structural validation at open, semantic rendering on demand. A selected page can still fail after indexing. |

### Font selection and outlines

MDR angles 90 and 270 select upright vertical SVG layout with OpenType vert substitutions. The worker requests a measurement from a temporary hidden SVG using the same loaded fonts. Horizontal runs use OffscreenCanvas. The optional variations and palette settings on openAfp apply to the document. Use a zero-based CPAL index. CSS support determines native palette rendering.

Explicit GLC chains resolve the MO:DCA identifier of the original font container and the mapped member name. Identifiers are protocol metadata and confer no trust. FreeType decomposes outlines into numeric line, quadratic and cubic segments. The shared SVG writer emits paths for Type 1, monochrome GLC, COLR v0 layers and direct solid PaintGlyph stacks in v1. A page may contain up to one million path segments. Glyph paths have no searchable text.

### Color glyphs

The worker evaluates [COLR v1](https://learn.microsoft.com/en-us/typography/opentype/spec/colr) paint graphs for explicit glyph IDs. It supports color lines, linear, radial and sweep gradients, nested glyphs, transforms, clips and isolated compositing. Complex paints are serialized as isolated SVG images from numeric geometry, generated fragment IDs and a fixed set of operators. Linear and two-circle radial paints use SVG gradients. When opacity varies, two additive ramps per interval interpolate premultiplied colors. Sweep paints use continuous CSS conic gradients in a transformed SVG foreignObject. The renderer generates the XHTML box itself and accepts no markup from the font. Alpha masks and isolated blend groups combine nested paints without a PNG fallback.

Use a browser supporting SVG 2 radial gradients with a focal radius, CSS conic gradients with sRGB interpolation, plus-lighter blending and foreignObject inside SVG images. The first page request probes an isolated SVG image for conic paint and additive blending. Failed decoding, blocked pixel access or a wrong sample selects portable rendering for complex glyphs. A second probe isolates errors in nested masks so independent gradients can stay vector. If worker canvas readback reports an invalid state, only the bounded paint commands are retried on a document canvas. Bitmap glyphs and raster images remain raster.

The worker limits each glyph to 2048 paint nodes, depth 32, 256 stops per gradient, 32,768 expanded paint visits and one million characters of SVG definitions and content. The page budget for encoded vector glyphs is 12 MB. Oversized graphs can fail rendering. Tests sample translucent gradients at native size and 8× zoom, check a sweep on the rendered page and exercise six nested XOR operations. For all 28 composite modes it requires SVG and checks alpha inside and outside the overlap. Exact RGB values are tested for a subset.

Browser shaping and fallback vary across platforms. The screen SVG depends on the loaded fonts until close. It is not a standalone export.

### Limits

| Scope | Maximum |
| --- | --- |
| Document | Below 2 GiB, four million fields, 100,000 pages and 64 nested groups |
| Page input | 16 MiB including up to 256 KiB of PTX |
| Shared resources | 64 embedded OpenType faces, 32 million expanded font bytes, 32 million encoded bytes and eight million image pixels |
| Page images | Four million pixels and 12 million encoded bytes |
| External resources | 64 files totaling 32 million bytes |
| CMYK profile | 16 MiB, with a minimum size of 132 bytes |

OpenType loading requires a readable OS/2 embedding policy permitting
preview. Rights flags are a technical check only. Verify permission to use
the document and its fonts.

## Decoder boundaries

JPEG object containers are a separate case. The index checks the classification, JPEG frame dimensions and byte envelope and retains compressed data. It allows 32 million pixels and 32 million encoded bytes for these resources, with at most 16 million pixels per frame. Each inclusion consumes page bytes. The browser decodes the embedded JPEG in SVG. The worker reuses up to 256 base64 strings with a combined limit of eight million characters. Each exported page remains self-contained. Invalid entropy data may fail at display time.

JPEG input is checked against the IOCA dimensions before createImageBitmap runs. The worker suspends and resumes the TeaVM codec around this call and queues other requests. FaxDecoder implements the run tables and vertical, horizontal and pass operations from [ITU-T T.4](https://www.itu.int/rec/T-REC-T.4-200307-I/en) and [T.6](https://www.itu.int/rec/T-REC-T.6-198811-I/en). Optional uncompressed fax extensions are rejected.

The first strong Unicode direction is resolved outside directional isolates using the build host's Unicode property data. The browser handles subsequent bidi ordering, substitutions and positioning within each run. Font selection rejects missing and ambiguous collection members, link cycles and unsupported embedding rights. See the [OpenType collection format](https://learn.microsoft.com/en-us/typography/opentype/spec/otff).

## Whole-point JPEG compatibility

For comparison with xAFP, use `openAfp(file, {wholePointJpegs: true})`.
This rounds the origin and size of axis-aligned JPEG placements to
whole points before display or SVG export. Rotated, mirrored and
sub-point images retain their original placements. The default is
`false` so fractional AFP positions remain intact.

The equivalent Java call is `page.withWholePointJpegs()` on a resolved
PageModel. The returned view shares its image data with the original.
Placement and sampling are independent choices. For the image-only
reference checks at 240 dpi the browser test sets
`svg.style.imageRendering = 'pixelated'` before display. The Java test
uses `RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR`. Filtered
sampling is generally preferable for small on-screen previews.

## Test and package

Run the following from the repository root after [building the viewer](#build-the-viewer).
Use the same Python environment, plus npm, Chrome or Chromium, DejaVu Sans
and Serif, URW NimbusRoman-Regular PFB, Inkscape, librsvg and Poppler.
Set `CHROME_BIN` if Chrome is outside the search path.

```sh
python3 -m pip install playwright==1.51.0 fonttools pillow
python3 tools/teavm/check_pack.py
python3 tools/make-test-font.py
python3 tools/teavm/test_browser.py
python3 tools/teavm/test_compat.py chromium
python3 tools/teavm/test_print.py inkscape rsvg-convert
```

| Check | Coverage |
| --- | --- |
| [Package contents](../tools/teavm/check_pack.py) | Runs `npm pack` locally. Verifies the complete archive against the allowlist and build inputs, then unpacks it into `target/consumer`. |
| [Check the npm examples](npm.md#build-the-npm-archive) | Install the archive in a clean client, compile the TypeScript example and open both example pages in Chromium. |
| [Browser integration](../tools/teavm/test_browser.py) | Compares JVM and browser SVG, validates field errors, direct page selection, compressed pixels and FOCA masks. Generates fixtures used by later tests. |
| Text and glyphs | Checks Arabic shaping across PTX fields, vertical advances, variable fonts, actual palette pixels, split GLC chains and incorrect identifiers. |
| [Cross-browser checks](../tools/teavm/test_compat.py) | Exercises screen and print colors, nested XOR alpha, solid paths and rejection of live embedded text. |
| [Print checks](../tools/teavm/test_print.py) | Converts print SVG through Inkscape and librsvg and checks PDF output with Poppler at 288 dpi. |

The browser subset compiles with Java 21 syntax and `java.base`. The JVM
reference adds `jdk.charsets`. The [Browser preview workflow](../.github/workflows/browser.yml)
also tests TypeScript consumption, Firefox, Playwright WebKit and native
Safari. The staged gallery runs in portrait and landscape WebKit touch
profiles. Only `main` can deploy to Pages. Post-deployment checks use
the public URL and include Safari in an iPad simulator. They provide no
coverage of physical iPads.

### Reproducing browser checks

The [browser workflow](../.github/workflows/browser.yml) runs Firefox,
WebKit and both tablet checks in a pinned Playwright Python image with
the engines and their system libraries already installed. Update the image
digest, its version and the Python client together. The Chromium job builds
the package and generates the synthetic inputs. Run `tools/make-test-font.py`
and `tools/teavm/test_browser.py` before `tools/teavm/test_compat.py` when
testing locally. The latter needs the fixtures in `target/consumer`.
Safari and the iPad simulator still run on macOS.

The container checks use Playwright 1.66.1. On a Linux host with the required
browser libraries, run the following in a separate Python environment
after generating the fixtures.

```sh
python3 -m pip install playwright==1.66.1
python3 -m playwright install firefox webkit
python3 tools/teavm/test_compat.py firefox
DEBUG=pw:browser python3 tools/teavm/test_compat.py webkit
```

With Playwright 1.56.0, one of six local WebKit 26.0 cold starts crashed
in Skia while compiling a colour conversion effect. WebKit 27.2 completed
ten consecutive cold starts on the same fixtures, including the gradient
and ICC checks. This is a local observation. The [earlier hosted job](https://github.com/carstenartur/afp/actions/runs/52433845054/job/162200721220)
reported only the initial title. The check now logs each stage and reports
page crashes separately. No colour tolerances or assertions were relaxed.

### Alpha release checklist

1. Confirm the intended version in [package.json](../tools/teavm/npm/package.json),
   [CITATION.cff](../CITATION.cff) and its release notes. Check the
   [browser distribution notices](provenance.md#browser-distribution).
2. Confirm Java CI and Browser preview succeeded on the **same push to main**.
   [AFP release](../.github/workflows/deploy-release.yml) consumes the
   `java-library`, `tested-archive` and `afp-demo` artifacts. The tested
   npm archive expires after three days. Browser preview performs only
   a publishing dry run.
3. For an authorized release, use the manual workflow's `verify` target
   to check artifact digests, the npm package name and the exact version.
   Review the generated `SHA256SUMS`. Confirm the intended tag and
   registry version are unused.
4. Choose `github`, `npm` or `both` only for an approved publication.
   The workflow publishes the verified tarball with provenance and the
   `alpha` tag. Check the published assets and registry integrity separately.

## CMYK conversion and JVM comparison

In the viewer, choose a trusted CMYK device profile under **External AFP
resources** before selecting the document. For the module API pass
`{cmykProfile: profileFile}` to `openAfp`. Without a profile the renderer
uses a device CMYK approximation. The profile applies to tiled CMYK JPEG
image bands. It leaves text, GOCA colors and the PDF/A output intent
unchanged.

The document worker loads an isolated Little CMS 2.20 instance when given
a trusted CMYK profile. The build pins the release archive by SHA-256 and
compiles the MIT core listed in [icc.sh](../tools/teavm/icc.sh). The package
includes the upstream notices. No plugins or input profiles are shipped.
The converter has a 64 MiB linear memory limit and no host file access.
It processes at most 16,384 pixels per call. Relative colorimetric conversion
uses the built-in sRGB destination with transform optimization disabled
to avoid additional lookup table interpolation.

### Local Chromium comparison

After Maven compilation, the preview build and the package check, run the
following with a local CMYK profile. Optional arguments after the output
directory are raw Begin Image through End Image streams in the same order
for both commands. Set CHROME_BIN for a local Chromium executable.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
javac -cp "$cp" -d target/preview-classes tools/teavm/IccGrid.java tools/teavm/IccReference.java
java -cp "$cp:target/preview-classes" io.github.carstenartur.afp.IccReference "$ICC" target/compare "$BIM"
python3 tools/teavm/test_icc.py "$ICC" target/compare "$BIM"
```

On 27 December 2026, Chromium 143 and Java 25 gave the following absolute
differences per 8-bit RGB channel. Each cell reports mean / maximum.
The grid compares the converter directly at 17 levels per CMYK channel.
The image checks compare decoded page PNGs with JVM pixels, including JPEG
decoding and tile assembly. Both TeaVM runtimes gave the same statistics.

| Local profile | 83,521 grid colors | bim.afp, 711 × 497 | Four tiles, 32 × 24 |
| --- | --- | --- | --- |
| default_cmyk.icc | 0.00778 / 1 | 0.00449 / 1 | 0 / 0 |
| ps_cmyk.icc | 0.00635 / 2 | 0.00242 / 1 | 0 / 0 |

The local Ghostscript profile SHA-256 values were
`8472fa1493a024b800b67dee9424835ec0c41ab79490200ae8ec4a689fd1b9a9`
and `020236a6458406743848a12c6be280e54bcd0fd8e2d4bea9c4899410cef98cb2`
respectively. These measurements cover the tested profiles and digital
sRGB values. They do not measure display calibration or printed output.

### Manual ICC regression on macOS

This optional check starts a Linux runner and a macOS runner. Confirm the
available runner budget and permission to use the external inputs first.
Open [ICC regression](https://github.com/carstenartur/afp/actions/workflows/icc-regression.yml)
under **Actions**, select **Run workflow**, choose the branch and start the run.
Linux builds and checks the npm package. macOS tests the unpacked package. The browser code and Java reference come from
the selected revision. No release or Pages deployment is performed.

The workflow summary contains 12 comparisons, covering native Safari,
Firefox and Chromium, each running the JavaScript and Wasm GC preview with
two CMYK input profiles. Each preview uses the same Little CMS WebAssembly
converter. The test wraps the unmodified BIM image object in a single AFP
page. It checks all 353,367 opaque pixels of the decoded PNG against the JVM
and compares the RGB bytes of each result with Safari JavaScript for the
same profile. It measures digital sRGB output before display or printer
calibration.

The check requires a mean absolute difference below 0.1 and a maximum
difference of at most 3 per 8-bit channel against the JVM, following the
local comparison above. The browser results must match each other exactly.
The two profiles must produce different output. Missing cases, unexpected
dimensions, transparency and failed input checks also fail the run.

#### Measured baseline

The [manual regression on main](https://github.com/carstenartur/afp/actions/runs/52315623579)
at [`b65267e`](https://github.com/carstenartur/afp/commit/b65267e88ff97806ad738f5ec3b91cc612360792)
passed **12 of 12 comparisons** on 28 December 2026. It reproduced the
[earlier baseline](https://github.com/carstenartur/afp/actions/runs/52209653843)
independently of PR CI. On macOS 15.8.3, Safari 27.2, Firefox 142.0.1 and
Chromium 141.0.7390.37 produced identical pixels per profile in both
runtimes. Each row covers the six combinations for one input profile.
The reference was Java 25.0.5. Differences are absolute 8-bit channel values.

| Input profile | Mean absolute difference | Maximum | Channels identical to JVM | Channels differing between browsers |
| --- | ---: | ---: | ---: | ---: |
| default_cmyk.icc | 0.0044863650 | 1 | 1,055,345 / 1,060,101 | 0 |
| ps_cmyk.icc | 0.0024186375 | 1 | 1,057,537 / 1,060,101 | 0 |

#### External data and cost

The [comparison action](../.github/actions/icc-regression/action.yml)
pins the [afplib image](https://github.com/yan74/afplib/tree/770eec9e745199cee5c69fddfaae595defa9e59f/org.afplib/testdata)
and [Artifex profiles](https://github.com/ArtifexSoftware/ghostpdl/tree/08c174469786167ef285beaf72906a4a3b38abf8/iccprofiles)
by revision, byte count and SHA-256. These files retain their original
terms. The macOS job downloads only those three test inputs into temporary
storage and removes them on exit. The package artifact contains no external
test data, and no rendered pages are uploaded. The project's MIT license
and the shipped third-party notices remain unchanged.

For an explicitly authorized same-repository PR, adding
`<!-- afp-icc-regression -->` to the PR description before opening or
synchronizing the PR opts its existing Safari job into this comparison.
Editing the description alone does not start a run. Regular pushes and
unmarked PRs do not run the external two-profile comparison.

### Large image memory check

The JVM converts at most 16,384 CMYK pixels per batch. A tile covering
the entire raster supplies its own output buffer. Multiple tiles still
require an assembly buffer and coverage checks. The Java2D adapter copies
pixels directly into its destination. For large PNGs the SVG writer emits
Base64 in blocks of at most 16,384 characters. The PNG, page pixels and
any complete SVG requested by the caller still require memory.

Run the allocation check on Java 25 with a local CMYK profile after compilation.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
javac -cp "$cp" -d target/measure tools/MeasureCmyk.java
java -XX:+UseSerialGC -XX:ActiveProcessorCount=1 -XX:TieredStopAtLevel=1 -Xmx190m \
  -cp "target/measure:$cp" io.github.carstenartur.afp.MeasureCmyk "$ICC"
```

Local results on 27 December 2026 with default_cmyk.icc and the same
deterministic 1,000 × 1,000 tile, using the second pass in each JVM.
The figures count bytes allocated by the calling Java thread. They exclude
page construction, native allocations and the browser process.

| Operation | e7f7563 | Bounded conversion and output |
| --- | ---: | ---: |
| ICC to opaque sRGB | 11,005,568 | 4,211,552 |
| Portable PNG and SVG to a digest stream | 30,688,296 | 4,063,520 |

Both SVG digests were `d0cdb10678e8548855bf65072386586e4f78105017bb3869cfd7865720c465de`.
With `-Xmx24m` the baseline exhausted the heap during Base64 encoding
and the updated writer completed both passes. A separate local streaming
check repeated the page containing the external BIM object 100 times.
Both versions finished with a 24 MiB heap and identical concatenated SVG
output. Repeated pages exercise document processing without storing
a collection of rendered pages.

### Opt-in external image comparison

After generating the consumer fixtures, set `AFP_TEST_BIM` to a trusted
local raw BIM stream. The runner wraps that object in a single page and
compares all rendered PNG pixels with the JVM for both JS and Wasm GC.
It uses the generated test profile unless `AFP_TEST_PROFILE` points to
a local CMYK device profile. Optional `AFP_TEST_CONTROLS` lists complete
single-page documents without CMYK images, separated by the OS path
separator. Their SVG must match with and without ICC after normalizing
the random font namespace. External inputs stay outside the package and
the temporary JVM reference directory is removed after the check.
Use JDK 21 or newer with `JAVA_HOME` set. Point `REF` to the authorized
local afplib checkout. Use Playwright with its Firefox browser installed,
or Selenium and enabled SafariDriver on macOS.

```sh
export AFP_TEST_BIM="$REF/org.afplib/testdata/bim.afp"
export AFP_TEST_CONTROLS="$REF/org.afplib.samples/testdata/start.afp:$REF/org.afplib.samples/testdata/ende.afp"
python3 tools/teavm/test_compat.py firefox
# On macOS with Safari automation enabled
python3 tools/teavm/test_compat.py safari
```

For the [pinned sample revision](external-afp-corpus.md#external-resource-and-cmyk-checks),
Firefox ESR 153.5.1 on Linux produced mean absolute differences of 0.00449
and 0.00242 per 8-bit RGB channel against Java 25 for default_cmyk.icc
and ps_cmyk.icc, respectively. The maximum was one level for both.
The generated profile gave 0.00256 and a maximum of one in both Firefox
and Chromium 143. Both runtimes passed both page controls.

Firefox also indexed a 26,071,118-byte AFP job made by repeating the
same image page 100 times. In each runtime the page images for requests
1, 50, 100 and 1 had the same digest with default_cmyk.icc enabled.
This checks random page access using repeated content.
