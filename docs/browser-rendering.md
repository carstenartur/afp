# Local AFP preview with TeaVM

Build a static viewer from the repository root with JDK 25, Maven, Python 3, Bash, GNU sed, sha256sum and curl.

```sh
python3 -m pip install ziglang==0.14.1
bash tools/teavm/build.sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory target/viewer
```

Open [the viewer](http://127.0.0.1:8080/) and select a file. The server delivers static assets only. The worker reads a local Blob in 256 KiB windows and validates the whole field sequence with the ANTLR grammar. The first page appears after indexing. Previous, Next and Go load a single page from its byte range. Closing or replacing a document terminates the worker and releases the font faces.

## Raster output

Use the modules from the same local build. The default `runtime: "auto"`
tries Wasm GC first and falls back to JavaScript on initialization failure.
Choose `"js"` or `"wasm"` to require one engine. The handle exposes
the actual engine as `runtime`. Page numbers start at one.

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
Discard partial output if a strip fails. `rasterFile(1, 5100, 6600, "png")`
returns a Blob. Selecting `"pdf"` embeds the raster as an image. Use
[doc.pdf](pdf.md) for native PDF and optional PDF/A-2b.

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

## AFP gallery

[Open the live gallery](https://carstenartur.github.io/afp/). GitHub Pages serves the static viewer and generated samples. On an iPad, tap **Eigene AFP-Datei öffnen** and select a document in Files. The picker allows files with unknown extensions so iPadOS can offer AFP streams. The parser validates the selected content.

The Browser preview workflow stages the site under `/afp/` and tests both portrait and landscape WebKit touch profiles. Only main can deploy. The live checks exercise the public URL and capture the rendered ticket in Safari on an Apple iPad simulator. These checks do not cover physical devices.

Open [the German demo](http://127.0.0.1:8080/demo.html) after starting the server above. Alternatively, download the **afp-demo** artifact from a successful [Browser preview run](https://github.com/carstenartur/afp/actions/workflows/browser.yml), extract it to a new directory and run `python3 start_demo.py` there. This launcher serves the extracted directory on loopback and opens the browser. Stop it with Ctrl+C. Direct file URLs cannot run the module worker.

The gallery opens a two-page ticket. Try the programme for a one-page layout or enter 1000 and press Enter in the measurement series. Zoom, switch to full screen where available, download the original sample, or save the current page with the [print API](#print-compatibility). The sample generator creates original RGB panoramas, IBM500 text and rules at build time. The PNG thumbnails are only for selection. All displayed pages come from parsing the AFP streams.

Your own files open through the picker or drag and drop. The demo reads them locally and requests only static assets and bundled examples. Close the document to release the worker. Use the regular viewer for mixed EBCDIC settings. Neither the gallery nor its sample documents ship in the npm package.

## Supported preview profile

| Input | Browser behavior |
| --- | --- |
| Embedded TrueType or OpenType | Shared BRS, BOC and MDR parsing. Named TTC/OTC members are relocated in memory and linked families form a fallback list. The worker measures with OffscreenCanvas. The browser shapes SVG text with the matching FontFace. |
| Unicode | UTF-16BE TRN for mapped fonts and horizontal and vertical UCT with automatic, LTR or RTL direction. Compatible UCT controls are joined across PTX fields. Runs retain combining marks and contextual shaping. Paragraph continuation, NFC selection, alternate RTL positions, suppressed advances and orthogonal MDR rotations are supported. |
| Legacy text | Single-byte, double-byte and explicitly paired mixed FOCA raster and Type 1 PFB fonts use embedded code pages, coded font aliases, original masks and advances. Unmapped text uses IBM500, 10 pt monospace and a six-point advance. |
| Images | Inline and print-file IOCA resources with row-aligned bilevel, gray or RGB samples, JPEG and MSB-first CCITT Group 3 (1D or mixed) and Group 4 strips. IOB placement uses the same geometry as the JVM. |
| Navigation | Structural validation at open, semantic rendering on demand. A selected page can still fail after indexing. |

MDR angles 90 and 270 select upright vertical SVG layout with OpenType vert substitutions. The worker requests a measurement from a temporary hidden SVG using the same loaded fonts. Horizontal runs use OffscreenCanvas. The optional variations and palette settings on openAfp apply to the document. Use a zero-based CPAL index. CSS support determines native palette rendering.

Explicit GLC chains resolve the MO:DCA identifier of the original font container and the mapped member name. Identifiers are protocol metadata and confer no trust. FreeType decomposes outlines into numeric line, quadratic and cubic segments. The shared SVG writer emits paths for Type 1, monochrome GLC, COLR v0 layers and direct solid PaintGlyph stacks in v1. A page may contain up to one million path segments. Glyph paths have no searchable text.

The worker evaluates [COLR v1](https://learn.microsoft.com/en-us/typography/opentype/spec/colr) paint graphs for explicit glyph IDs. It supports color lines, linear, radial and sweep gradients, nested glyphs, transforms, clips and isolated compositing. Complex paints are serialized as isolated SVG images from numeric geometry, generated fragment IDs and a fixed set of operators. Linear and two-circle radial paints use SVG gradients. When opacity varies, two additive ramps per interval interpolate premultiplied colors. Sweep paints use continuous CSS conic gradients in a transformed SVG foreignObject. The renderer generates the XHTML box itself and accepts no markup from the font. Alpha masks and isolated blend groups combine nested paints without a PNG fallback.

Use a browser supporting SVG 2 radial gradients with a focal radius, CSS conic gradients with sRGB interpolation, plus-lighter blending and foreignObject inside SVG images. The first page request probes an isolated SVG image for conic paint and additive blending. Failed decoding, blocked pixel access or a wrong sample selects portable rendering for complex glyphs. A second probe isolates errors in nested masks so independent gradients can stay vector. If worker canvas readback reports an invalid state, only the bounded paint commands are retried on a document canvas. Bitmap glyphs and raster images remain raster.

The worker limits each glyph to 2048 paint nodes, depth 32, 256 stops per gradient, 32,768 expanded paint visits and one million characters of SVG definitions and content. The page budget for encoded vector glyphs is 12 MB. Oversized graphs can fail rendering. Tests sample translucent gradients at native size and 8× zoom, check a sweep on the rendered page and exercise six nested XOR operations. For all 28 composite modes it requires SVG and checks alpha inside and outside the overlap. Exact RGB values are tested for a subset.

Browser shaping and fallback vary across platforms. The screen SVG depends on the loaded fonts until close. It is not a standalone export.

Limits are less than 2 GiB per file, four million fields, 100,000 pages, 64 nested groups, 16 MiB per page and 256 KiB of PTX per page. Shared resources allow 64 embedded OpenType faces, 32 million expanded font bytes, 32 million encoded bytes and eight million image pixels. A page allows four million image pixels and 12 million encoded image bytes. OpenType loading requires a readable OS/2 embedding policy permitting preview. Rights flags are a technical check only. Verify permission to use the document and its fonts.

## Mixed FOCA text

When a print stream retains EBCDIC shift controls inside TRN, identify the two local font IDs from the page MCF. Enter them under **Mixed EBCDIC text** before choosing the file or pass the pairs to the module.

```js
const preview = await openAfp(file, {
  mixedFonts: [{singleByte: 2, doubleByte: 3}]
})
```

This example starts with local font 2. Shift-out (0x0E) selects 3 and shift-in (0x0F) restores 2. The shift state lasts across adjacent TRN and PTX fields in a presentation text object. A two-byte character can span adjacent TRNs. Finish the pair before another control and shift back before a font change or the end of the object. Unconfigured fonts treat both bytes as ordinary data. Explicit SCFL changes between fixed-width faces continue to work without options.

CPI formats 0xFE and 0xFF supply optional Unicode labels. Visible glyph groups use escaped SVG aria-label values. This preserves the original font geometry and the order of combining and supplementary characters. Missing mappings, explicitly empty sequences and labels containing XML-incompatible characters produce no label. The optional CPC default applies to absent entries only.

## Decoder boundaries

JPEG object containers are a separate case. The index checks the classification, JPEG frame dimensions and byte envelope and retains compressed data. It allows 32 million pixels and 32 million encoded bytes for these resources, with at most 16 million pixels per frame. Each inclusion consumes page bytes. The browser decodes the embedded JPEG in SVG. The worker reuses up to 256 base64 strings with a combined limit of eight million characters. Each exported page remains self-contained. Invalid entropy data may fail at display time.

JPEG input is checked against the IOCA dimensions before createImageBitmap runs. The worker suspends and resumes the TeaVM codec around this call and queues other requests. FaxDecoder implements the run tables and vertical, horizontal and pass operations from [ITU-T T.4](https://www.itu.int/rec/T-REC-T.4-200307-I/en) and [T.6](https://www.itu.int/rec/T-REC-T.6-198811-I/en). Optional uncompressed fax extensions are rejected.

The first strong Unicode direction is resolved outside directional isolates using the build host's Unicode property data. The browser handles subsequent bidi ordering, substitutions and positioning within each run. Font selection rejects missing and ambiguous collection members, link cycles and unsupported embedding rights. See the [OpenType collection format](https://learn.microsoft.com/en-us/typography/opentype/spec/otff).

## Print compatibility

Use `await preview.printSvg(1)` for a serialized page with SVG 1.1 image references. Ordinary paths and solid layers remain vector. Complex COLR paints use a worker canvas with explicit premultiplied stop interpolation, transformed clip paths and isolated composites. The renderer samples four times per point up to 1024 pixels per em. Limits include four million raster pixels per page, 32 million pixel-by-paint operations per page and eight million temporary surface pixels per glyph. Live embedded text causes an error to avoid silently substituting private fonts. Generic text still depends on installed fonts.

After generating the fixtures, run `python3 tools/teavm/test_compat.py chromium` and `python3 tools/teavm/test_print.py inkscape rsvg-convert`. Poppler checks the resulting PDFs at 288 dpi. The compatibility script also accepts `firefox`, `webkit` (Playwright) and `safari` (macOS, Selenium and enabled SafariDriver). The jobs share synthetic AFP inputs and unpacked npm modules for one day. They check screen and print colors, nested XOR alpha, solid paths and rejection of live embedded text.

## Test and package

After the package check below, generate fonts with `python3 tools/make-test-font.py` and run `python3 tools/teavm/test_browser.py` with Playwright, Chrome, Pillow, FontTools and installed DejaVu Sans, DejaVu Serif and URW NimbusRoman-Regular PFB fonts. Set CHROME_BIN for a nonstandard executable. The test compares JVM and browser SVG, validates field errors, exercises direct page selection, checks compressed image pixels and transparent FOCA masks and compares joined Arabic text split across PTX fields with isolated character advances. The synthetic variable font checks vertical advances after substitution, axis widths and actual CPAL pixels. A split GLC chain checks placement and rejects a different identifier. Java preview sources compile with java.base and the JVM reference adds jdk.charsets.

Run `python3 tools/teavm/check_pack.py` after building. It executes npm pack locally and checks every member of the resulting archive against the allowlist and build inputs. The Chrome test uses modules unpacked from this archive in `target/consumer`. The [ES module API](../tools/teavm/npm/README.md) includes TypeScript declarations. The sample UI stays outside the package.

### Alpha release checklist

1. Run Browser preview on the intended main commit. Wait for Java CI, Chromium, Firefox, WebKit and Safari. Discard archives from incomplete or failing runs.
2. Download `tested-archive` within three days. Verify `sha256sum --check SHA256SUMS` and compare the digest against the build log. Use this exact tarball without repacking. Review the [notices](provenance.md#browser-distribution).
3. Confirm npm account access to `@carstenhammer`, that the planned version of `@carstenhammer/afp` is unpublished and the intended public tag is `alpha`. The dry run cannot validate publishing rights.
4. Only after release approval, authenticate for the intended scope and publish the checked tarball with public access and the alpha tag. Verify the registry integrity against npm pack output. For automated publishing configure trusted publishing and provenance separately. This workflow has read-only repository access and never publishes.

## External AFP resources

In the local preview, expand **External AFP resources** before selecting the document. The picker applies to one open operation. Select the files again for the next job.

```js
const preview = await openAfp(documentFile, {resources: [groupFile, segmentFile]})
try {
  container.replaceChildren(await preview.page(1))
  await waitForClose()
} finally {
  container.replaceChildren()
  preview.close()
}
```

The worker reads up to 64 local Blobs totaling 32 MB. Each must contain complete resource groups, named AFP resources, overlays or page segments. The document and resources are indexed separately. The worker never fetches a resource by name. GOCA paths retain their vector geometry and use page-specific clipping identifiers.

For AFP generated with Apache FOP's default line width correction of 2.5,
use `openAfp(file, {gocaNormalWidthPt: 0.4})` or enter 0.4 under GOCA line
width before opening the document. Zero or omission selects one graphics
unit. Positive fallback values range from 0.05 to 3276.75 points. An explicit
positive normal line width in the graphics descriptor takes precedence.

GOCA supports rotated areas, fit, fill and trim mappings, device-font
IBM500 text, markers, bilevel images, standard hatch and dot patterns,
single-image bilevel tiles and selected RGB gradients. The worker scopes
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

## Local PDF download

Open the document in the local viewer and expand **Export all pages as
PDF**. Choose a trusted static TrueType fallback for live text. A local
sRGB ICC profile enables experimental PDF/A-2b. See [PDF output](pdf.md)
for API examples, restrictions, independent validation and performance.

## CMYK conversion and JVM comparison

The document worker loads an isolated Little CMS 2.20 instance when given
a trusted CMYK profile. The build pins the release archive by SHA-256 and
compiles the MIT core listed in [icc.sh](../tools/teavm/icc.sh). The package
includes the upstream notices. No plugins or input profiles are shipped.
The converter has a 64 MiB linear memory limit and no host file access.
It processes at most 16,384 pixels per call. Relative colorimetric conversion
uses the built-in sRGB destination with transform optimization disabled
to avoid additional lookup table interpolation.

After Maven compilation, the preview build and the package check, run the
following with a local CMYK profile. Optional arguments after the output
directory are raw Begin Image through End Image streams in the same order
for both commands. Set CHROME_BIN for a local Chromium executable.

```sh
javac -cp target/classes -d target/preview-classes tools/teavm/IccGrid.java tools/teavm/IccReference.java
java -cp target/classes:target/preview-classes io.github.carstenartur.afp.IccReference "$ICC" target/compare "$BIM"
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

Open [ICC regression](https://github.com/carstenartur/afp/actions/workflows/icc-regression.yml)
under **Actions**, select **Run workflow**, choose the branch and start the run.
This uses one Linux job to build and check the npm package and one macOS job
to test the unpacked package. The browser code and Java reference come from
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

The [28 December 2026 run](https://github.com/carstenartur/afp/actions/runs/52209653843)
used the package from [PR #46](https://github.com/carstenartur/afp/pull/46)
with Java 25.0.5 on macOS 15. Safari 27.2, Firefox 142.0.1 and Chromium
141.0.7390.37 produced identical pixels for each profile in both runtimes.
Each row applies to all six browser and runtime combinations.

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
javac -cp target/classes -d target/measure tools/MeasureCmyk.java
java -XX:+UseSerialGC -XX:ActiveProcessorCount=1 -XX:TieredStopAtLevel=1 -Xmx190m \
  -cp target/measure:target/classes io.github.carstenartur.afp.MeasureCmyk "$ICC"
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
Use JDK 21 or newer with JAVA_HOME set.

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
