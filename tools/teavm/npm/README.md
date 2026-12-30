# @carstenhammer/afp · Local print preview

Use **`openAfp`** to display an Advanced Function Presentation (AFP)
document one page at a time. A dedicated worker reads a local `File` or
`Blob` and supports SVG, raster and PDF output. No conversion service is
required.

**Building from source?** The [PPML preview](#ppml-image-preview-in-a-development-checkout)
adds `openPpml` for image-based variable data jobs. Try the
[two-document example](https://carstenartur.github.io/afp/?sample=muster)
in the hosted gallery. The PPML API is absent from the published alpha.3.

[Try the gallery](https://carstenartur.github.io/afp/) · [Full viewer](https://carstenartur.github.io/afp/viewer.html) · [Integration and TypeScript](https://github.com/carstenartur/afp/blob/main/docs/npm.md) · [API declarations](https://github.com/carstenartur/afp/blob/main/tools/teavm/npm/index.d.ts) · [Source](https://github.com/carstenartur/afp)

**Choose a build.** The [first-page example](#display-the-first-page) uses
[0.1.0-alpha.3 on npm](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3).
The [second alpha](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.2)
remains available and also runs the first-page example. Check the installed
`index.d.ts` for your exact API. The hosted viewer adds controls for navigation,
validation, inspection and comparison.

| Browser API | npm `0.1.0-alpha.2` | npm `0.1.0-alpha.3` | Local build from `main` |
| --- | --- | --- | --- |
| AFP to SVG, raster images and PDF, external AFP resources | Yes | Yes | Yes |
| AFP `text()`, `pageRange()` | No | Yes | Yes |
| AFP PDF `bookmarks`, ICC `cmykProfile` | No | Yes | Yes |
| PPML `documents`, `pageInfo()`, JPEG and PNG preview | No | No | Yes |

> **Experimental support.** The AFP worker indexes the complete stream before it
> renders a page. An individual page can still fail if a resource is missing
> or a drawing operation is unsupported. Check representative files before
> relying on the output.

## Display the first page

Start in an empty directory with npm and Python 3 available. Pin this
release from the registry and keep the lockfile with your project.

```sh
npm install --save-exact --ignore-scripts @carstenhammer/afp@0.1.0-alpha.3
```

For a new project with default settings, `npm install @carstenhammer/afp`
uses the `latest` tag. To select the `alpha` tag, use
`npm install @carstenhammer/afp@alpha`. Tags can move independently.
Check them with `npm view @carstenhammer/afp dist-tags --json`.

For an offline installation, [verify the archive](https://github.com/carstenartur/afp/blob/main/docs/npm.md#install-from-npm)
from the [GitHub prerelease](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3)
against its `SHA256SUMS`. For a [local build](https://github.com/carstenartur/afp/blob/main/docs/npm.md#build-the-npm-archive),
use the checksum from that build. Install either archive with
`npm install --offline --ignore-scripts ./carstenhammer-afp-0.1.0-alpha.3.tgz`.

Copy the complete installed package into a new static directory.

```sh
npm ls @carstenhammer/afp
mkdir -p public/afp
cp -R node_modules/@carstenhammer/afp/. public/afp/
```

Save the following as `public/index.html`.

```html
<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Local AFP preview</title>
<style>main svg { max-width: 100%; height: auto }</style>
<label>AFP document <input type="file"></label>
<button disabled>Close</button>
<output aria-live="polite"></output>
<main></main>
<script type="module">
  import {openAfp} from './afp/index.mjs'

  const picker = document.querySelector('input')
  const close = document.querySelector('button')
  const status = document.querySelector('output')
  const view = document.querySelector('main')
  let current

  function reset() {
    current?.abort()
    current = undefined
    close.disabled = true
    view.replaceChildren()
    status.textContent = ''
  }

  close.onclick = reset
  picker.onchange = async () => {
    const file = picker.files[0]
    if (!file) return
    picker.value = ''
    reset()
    const controller = new AbortController()
    current = controller
    close.disabled = false
    status.textContent = 'Indexing…'
    try {
      const doc = await openAfp(file, {signal: controller.signal})
      const page = await doc.page(1)
      if (current !== controller) return
      view.replaceChildren(page)
      status.textContent = `Page 1 of ${doc.pageCount} · ${doc.runtime}`
    } catch (error) {
      if (current !== controller) return
      reset()
      status.textContent = error.message
    }
  }
</script>
</html>
```

Start the server and open [localhost](http://127.0.0.1:8080/).

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory public
```

Choose a file or try [the two-page ticket](https://carstenartur.github.io/afp/samples/reise.afp).
Expect `Page 1 of 2` and the selected runtime. **Close** aborts
indexing or releases the active document. The package omits the sample UI
and gallery documents.

When your toolchain resolves npm imports, you can import
`{openAfp}` from `'@carstenhammer/afp'` instead. Preserve all relative
worker, module and WebAssembly URLs in the deployed output.

## Choose an output

The following calls use an AFP document. All page numbers start at 1.
Both ends of a range are inclusive.
Keep the handle open while using live SVG. Call `doc.close()` when
finished or abort the signal passed to `openAfp`.

| Call on an open document | Result | Use |
| --- | --- | --- |
| `await doc.page(1)` | `SVGSVGElement` | Display in the DOM with document fonts and images |
| `await doc.text(1)` | `string` | **alpha.3** · Read resolved text runs and mapped glyph labels in paint order, up to 1,048,576 UTF-16 units. No OCR. |
| `await doc.pageRange(1)` | `{start, length}` | **alpha.3** · Locate BPG through EPG in the original file. The byte offset is zero-based. |
| `doc.pages(first, last)` | Async iterator of SVG elements | Process a page range in order |
| `await doc.printSvg(1)` | SVG string | Save a page with portable image references |
| `await doc.raster(1, 600, 800)` | `ImageData` | Draw a white-backed preview on a canvas |
| `doc.rasterBands(1, 5100, 6600)` | Async iterator of `{top, image}` | Process high-resolution rows in sequence |
| `await doc.rasterFile(1, 5100, 6600, 'png')` | `Blob` | Save a PNG or choose `'pdf'` for one flattened image |
| `await doc.pdf({font})` | `Blob` | Export a document or page range as PDF |

### Large files

The iterator requests a new page only when the consumer is ready. Breaking
the loop leaves the handle open for random access. This example accepts an
async callback that finishes using each page before returning.

```js
async function processPages(file, consume) {
  const doc = await openAfp(file, {sharedPhotos: true})
  try {
    for await (const page of doc.pages()) {
      await consume(page)
    }
  } finally {
    doc.close()
  }
}
```

The default embeds JPEGs inline. Shared mode reuses up to 256 JPEGs
totaling eight million compressed bytes through object URLs. Later images
stay inline. Closing or aborting revokes the URLs.

### Raster pages

Use `ctx.putImageData(image, 0, 0)` for a raster preview. The full page
scales to the requested width and height. Preserve its aspect ratio to avoid
distortion. Dimensions must be integers from 1 through 16,384. A single
`raster()` call or strip can contain up to four million pixels.

The worker uses the shared Java scan converter, local font faces and the
browser JPEG decoder. Some compound strokes and clips require a second pass
through print SVG. Use `{strict: true}` as the fourth argument to `raster()`
to reject those operations. Invalid data and resource limits propagate in
both modes.

For high resolution, consume strips in order and discard partial output on
error. The default strip height is 128. The final strip can be shorter.
The page limit for `rasterBands()` and `rasterFile()` is 64 million pixels.
The worker reuses the most recently interpreted page and replays its marks
for each strip. Raster files accumulate compressed output.

```js
for await (const {top, image} of doc.rasterBands(1, 4960, 7016)) {
  await writeRows(top, image)
}
```

Supply your own `writeRows` callback.

## Print SVG

Save the returned string with `new Blob([xml], {type: 'image/svg+xml'})`.
Paths and solid layers stay vector. Complex COLR glyphs are rendered as
PNG at four samples per point, capped at 1,024 pixels per em. Live embedded
text requires outlines for export. Generic text still depends on the
destination fonts. Check the printed proof before production use.

## Local PDF export

Supply `font` as a `Uint8Array` containing a trusted, embeddable static
TrueType font for live text. The PDF embeds the entire font when used.
Use `first` and `last` to select pages. For experimental PDF/A-2b, also
provide a trusted sRGB display ICC profile as `srgbProfile`. Both inputs
are limited to 16 MiB each.

```js
const font = new Uint8Array(await fontFile.arrayBuffer())
const pdf = await doc.pdf({first: 1, last: 1, font})
```

**alpha.3** adds `bookmarks: [{title: 'Cover', page: 1}]` to the PDF options.
Titles are visible to recipients. Supply entries in
preorder with depth zero at the root and a one-based page number **within
the PDF**. The first exported page is always PDF page 1.

The exporter checks the ICC header only. Validate the output with veraPDF
before archiving it. Existing outlines remain graphics. Unresolved live
embedded fonts, gradients and unsupported paints can cause export to fail.
The PDF output limit is 128 MiB.

## External AFP resources

Pass up to 64 local resource files totaling 32 million bytes when opening
the document. Use complete resource groups, named resources, overlays or
page segments. Resources are indexed separately and never fetched by name.

```js
const doc = await openAfp(file, {
  resources: [groupFile, segmentFile],
  gocaNormalWidthPt: 0.4
})
```

For Apache FOP jobs with the default line width correction of 2.5,
`0.4` points is the corresponding normal width. Zero or omission uses one
graphics unit. Positive fallback values range from 0.05 to 3276.75 points.
An explicit positive descriptor width takes precedence.

### Font and image support

| Option or feature | Behavior |
| --- | --- |
| `wholePointJpegs: true` | Round axis-aligned JPEG placements for comparison with xAFP. The default preserves fractional positions. |
| `mixedFonts: [{singleByte: 2, doubleByte: 3}]` | Shift-out and shift-in switch between the selected local FOCA IDs. Finish the shifted run before changing fonts or ending the object. |
| `variations: {wdth: 120}` | Request a variable font axis. Each tag has four ASCII letters, numbers or spaces. |
| `palette: 1` | Request the second CPAL palette. Requires a matching font and browser CSS support. |
| Embedded fonts | Horizontal and vertical Unicode, linked fonts and named collection members, raster masks, Type 1 outlines and selected COLR paints. |
| Unmapped text | Diagnostic IBM500 monospace. Check your code page before trusting the output. |
| IOCA | Raw bilevel, gray, RGB, JPEG and CCITT Group 3 and 4 strips. |
| GOCA | Rotated areas, mapping modes, device-font IBM500 text, markers, bilevel images, patterns and selected RGB gradients. The alpha.3 preview also approximates device CMYK gradients in RGB. |
| Barcodes | Selected Data Matrix objects. The alpha.3 build adds Code 128, QR Code and PDF417. Verify scans at the intended print resolution. |

The browser checks isolated SVG support before painting complex glyphs.
It can use a bounded canvas fallback for unsupported gradients or masks.
Oversized paint graphs can still fail. See the [rendering details](https://github.com/carstenartur/afp/blob/main/docs/browser-rendering.md#supported-preview-profile)
for limits and font requirements.

## CMYK input profiles

**alpha.3** · Deploy `icc.mjs` and `icc.wasm` alongside
the worker. Earlier packages lack the `cmykProfile` option. Supply your own
profile with permission to use it. The package contains no print profiles.

```js
const doc = await openAfp(file, {cmykProfile: profileFile})
```

Supply a trusted CMYK device profile as a local `Blob` from 132 bytes to
16 MiB. The worker loads Little CMS WebAssembly on demand and converts
tiled CMYK JPEG bands to sRGB with relative colorimetric intent.
An unusable profile rejects the open operation. Omission selects a device
CMYK approximation. The profile belongs to this document only. Text,
GOCA colors and the PDF/A output intent are independent settings.

## Deployment and licensing

- Serve over HTTPS or loopback with ES modules and module workers.
  Serve WebAssembly as `application/wasm`.
- The default `runtime: 'auto'` tries Wasm GC first and falls back to
  JavaScript on initialization failure. Use `'wasm'` or `'js'` to require one.
  Both modes use the WebAssembly font module.
- Check your content security policy for local workers, same-origin
  fetches, WebAssembly compilation, dynamic styles and `data:` images.
  Shared AFP photos, print SVG raster fallback and PPML previews also
  require `blob:` images.
- The worker reads selected files locally. Serve your own copy for sensitive
  jobs and review any logging, third-party scripts or upload handlers in
  the host application. Treat exported files as sensitive too.
- Use only documents and fonts you have permission to display or embed.
  The original AFP and PPML sources are MIT licensed. The browser package includes
  third-party components under their own terms. Retain `LICENSE`, `NOTICE`
  and `licenses/` with redistributed bundles.

See [worker and deployment troubleshooting](https://github.com/carstenartur/afp/blob/main/docs/npm.md#troubleshooting)
for MIME types, CSP, missing assets and version mismatches.

Portions of this software are copyright © 2025 The FreeType Project (www.freetype.org). All rights reserved.

## PPML image preview in a development checkout

**Unreleased.** Build the [local npm archive](https://github.com/carstenartur/afp/blob/main/docs/npm.md#build-the-npm-archive)
from a checkout containing `ppml.mjs`. Install that tarball in a fresh
project and serve the complete module from localhost or HTTPS. Use a
bundler or [import map](https://github.com/carstenartur/afp/blob/main/docs/npm.md#use-typescript)
to resolve the package name in this example.

```js
import {openPpml} from '@carstenhammer/afp'

export async function showPpml(file, host, resources = new Map(), number = 1) {
  const job = await openPpml(file, {resources})
  try {
    const record = job.documents.find(item => item.number === number)
    if (!record) throw new RangeError('Unknown PPML document')
    host.replaceChildren(await job.page(record.first))
    return () => { host.replaceChildren(); job.close() }
  } catch (error) {
    job.close()
    throw error
  }
}
```

Download the [three-page PPML sample](https://carstenartur.github.io/afp/samples/muster.zip)
and select the ZIP as `file`. With a dedicated preview element named
`host`, run `const close = await showPpml(file, host, new Map(), 2)`.
The second document starts on page 3. Call `close()` before replacing
or removing the preview.

Pass a local XML or ZIP `Blob`. For separate resources, map each exact
relative path to a local `Blob`, for example
`new Map([['images/logo.png', logoFile]])`. To cancel, supply an `AbortSignal` as
`signal`. The browser reads the XML on the main thread. It never follows
a resource URL. The [PPML guide](https://carstenartur.github.io/afp/docs/ppml.html)
explains the supported subset.

- `documents` gives one-based inclusive page ranges and optional labels.
  `pageInfo(n)` lists the document, page label, dimensions in points,
  expanded source count and media types, even for unsupported formats.
- `page(n)` returns a new SVG for JPEG and PNG resources. Other media fail
  that page explicitly. Keep the handle open while using the SVG and
  call `close()` to release its local image URLs.
- ZIPs require one top-level `.ppml` manifest. Deflated entries need
  `DecompressionStream('deflate-raw')`. Limits include 8 MiB XML, 32 MiB
  per resource, 64 MiB total, 2,048 package entries, 8,192 sources per
  page and 16 million decoded pixels across up to 1,024 images per page.
  Optional external data checksums must use SHA-256.
