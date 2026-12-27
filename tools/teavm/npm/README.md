# AFP browser preview

Experimental local viewer for a subset of IBM AFP. The file stays in a dedicated browser worker. Open a file from a user-controlled file picker and render one page at a time.

```js
import {openAfp} from '@carstenhammer/afp'

const preview = await openAfp(file, {variations: {wdth: 120}, palette: 1})
try {
  container.replaceChildren(await preview.page(1))
  await waitForClose()
} finally {
  container.replaceChildren()
  preview.close()
}
```

By default, the worker tries Wasm GC and falls back to the JavaScript interpreter
if module initialization fails. Use `{runtime: 'wasm'}` to require Wasm GC, or
`{runtime: 'js'}` to force JavaScript. Read `preview.runtime` to verify the
selected interpreter. Both modes use the separate font module. Serve
`preview.wasm` with MIME type `application/wasm` and keep
`preview-runtime.mjs` next to the worker.

The optional settings above request a width coordinate and the second CPAL palette. Omit both to use font defaults. Axis names contain four ASCII letters, numbers or spaces. A non-default palette needs a corresponding font palette and browser CSS support.

Supply your own File, container and close event. Pages start at 1. Pass an AbortSignal in the options to cancel indexing. Serve over HTTPS or localhost with ES modules and module workers. Keep the worker, preview, direction, fonts, colr, vector, portable and code page modules and fonts.wasm, icc.mjs and icc.wasm beside index.mjs. Allow local workers, same-origin fetch, WebAssembly compilation, dynamic styles and data PNG and SVG images in your content security policy. No runtime network service or npm dependency is required.

### Large files

Use the asynchronous page iterator to keep only the current SVG. The optional
range is one-based and inclusive. Each iteration waits for the consumer.
Breaking the loop leaves the handle open for random access.

```js
const job = await openAfp(file, {sharedPhotos: true})
try {
  for await (const svg of job.pages()) {
    container.replaceChildren(svg)
    await consumePage(svg)
  }
} finally {
  container.replaceChildren()
  job.close()
}
```

Supply your own asynchronous `consumePage`. Shared JPEGs require `blob:`
in `img-src` alongside `data:`. This option defaults to false. The handle
retains up to 256 JPEG resources totaling eight million compressed bytes.
Additional photos stay inline. Closing or aborting revokes temporary URLs.
Use `printSvg(number)` to export a standalone page.

### Font and image support

The browser shapes horizontal and vertical Unicode text using embedded TrueType, OpenType, linked fonts and named collection members. One- and two-byte FOCA raster fonts retain their original masks. Counted Unicode mappings supply accessible labels for visible glyphs. Sectioned raster aliases dispatch on the first byte. Unmapped legacy text uses diagnostic IBM500 monospace. IOCA supports raw bilevel, gray and RGB, JPEG and CCITT Group 3 and 4 strips. FOCA Type 1 PFB, scalable GLC outlines and solid color layers become SVG paths. COLR v1 uses isolated SVG gradients, masks and blend groups. Continuous sweeps require CSS conic gradients with sRGB interpolation inside SVG foreignObject images. Two-circle radial gradients require SVG 2 focal radii. Translucent gradients and nested composites use additive blending (plus-lighter). A one-time pixel test checks the browser's isolated SVG support. Incompatible paints use a bounded canvas renderer. If only the nested mask probe fails, independent gradients stay vector. A document canvas handles paints when worker readback is unavailable. Oversized graphs can still fail. GLC uses the original container identifier and requires the named member for collections. A page may fail after successful indexing. Use only files and fonts you have permission to display. This package does not grant font redistribution rights.

For mixed EBCDIC data, pass `{mixedFonts: [{singleByte: 2, doubleByte: 3}]}` as the second argument to openAfp, replacing 2 and 3 with local font IDs. Shift-out and shift-in then switch between the two fonts. Complete each shifted run before changing fonts or ending the text object. Omit the option for fixed-width codes.

Portions of this software are copyright © 2025 The FreeType Project (www.freetype.org). All rights reserved.

Original AFP sources are MIT licensed. Retain LICENSE, NOTICE and licenses/ with redistributed bundles. See [the browser guide](https://github.com/carstenartur/afp/blob/main/docs/browser-rendering.md).

## Raster pages

Call `const image = await preview.raster(1, 600, 800)` for a white-backed
ImageData, then use `ctx.putImageData(image, 0, 0)`. The full page is scaled
to the requested width and height. Choose the page aspect ratio to avoid
distortion. Dimensions must be integers in 1–16384 with at most four million
pixels total. The worker uses the shared Java scan converter, local font
faces and the browser JPEG decoder. Some compound strokes and clips require
a second pass through the print SVG renderer. Allow blob images for that
fallback. It can fail if live embedded text cannot be outlined.

For a single raster file use
`await preview.rasterFile(1,5100,6600,'png',128)` or select `'pdf'`.
The worker compresses RGB rows directly and returns a Blob. Only encoded
chunks accumulate. The PDF contains one flattened RGB image. Use preview.pdf
for vector or archival output. Raster calls share the last interpreted page
until it is replaced or the worker closes.

For high resolution consume strict strips in sequence. The last image can
have fewer rows. Discard partial output on error. Each strip replays the page.
The limits are 64 million pixels per page, four million per strip and
16,384 pixels per axis. The default strip height is 128.

```js
for await (const {top, image} of preview.rasterBands(1, 4960, 7016)) {
  await writeRows(top, image)
}
```

Use `preview.raster(1, 600, 800, {strict:true})` to require direct rendering.
An unsupported operation then rejects the promise. Invalid data and resource
limits propagate in both modes. Keep the handle open until the promise settles.

## Print SVG

Call `const xml = await preview.printSvg(1)` before closing the handle. Save the string as UTF-8 SVG, for example with `new Blob([xml], {type:'image/svg+xml'})`. Paths and lines stay vector. Complex COLR glyphs are embedded as PNG at four samples per point, capped at 1024 pixels per em. This avoids browser-specific SVG features when printing through Inkscape or librsvg.

The export rejects pages with live embedded text because their private FontFace resources are unavailable to external programs. Generic text still depends on the destination fonts. Check the printed proof before production use.

## CMYK input profiles

Pass a trusted CMYK device profile as a local Blob of at most 16 MiB.

```js
const preview = await openAfp(documentFile, {cmykProfile: profileFile})
```

The worker loads Little CMS WebAssembly on demand for either runtime.
Tiled CMYK JPEG bands are converted to sRGB using relative colorimetric
intent. An unusable profile rejects the open operation. Omit the option for
device CMYK approximation. The profile belongs to this document only.
Text, GOCA colors and the PDF/A output intent are independent settings.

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

## Local PDF export

With the document still open, call `await preview.pdf({font})` to obtain
a PDF Blob. Supply a Uint8Array containing a trusted, embeddable static
TrueType font for live text. The full font is embedded when used.
Use `first` and `last` to select an inclusive one-based range.
For experimental PDF/A-2b, also supply `srgbProfile` as a Uint8Array
containing a verified sRGB display ICC profile. Check the actual file
with veraPDF before archiving it. The exporter checks the ICC header
only. Existing outlines remain graphics. Unresolved live embedded fonts,
gradients and unsupported paints cause export to fail. The output limit
is 128 MiB. No server, print dialog or page screenshot is involved.
