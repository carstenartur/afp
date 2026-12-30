# Embed the AFP renderer with npm

[Install from npm](#install-from-npm) · [First page in HTML](../tools/teavm/npm/README.md#display-the-first-page) · [TypeScript](#use-typescript) · [Local build](#build-the-npm-archive) · [PPML](#preview-ppml-from-source) · [Troubleshooting](#troubleshooting)

Use **`@carstenhammer/afp`** when your web application owns the file picker,
navigation and output. It reads an AFP `File` or `Blob` in a dedicated
browser worker. A Java installation is unnecessary at runtime. For a ready-made
interface, [open the full viewer](https://carstenartur.github.io/afp/viewer.html)
or [run a downloaded copy](browser-rendering.md#run-a-downloaded-viewer).

**PPML is available from source.** [Preview a variable data job](#preview-ppml-from-source)
with the local package or [try it in the gallery](https://carstenartur.github.io/afp/?sample=muster).
The registry versions below predate that API.

## Choose a version

Use [0.1.0-alpha.3 on npm](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3)
for the AFP examples below. The [GitHub prerelease](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3)
includes the same npm archive, a separate viewer demo and the Java library.
[0.1.0-alpha.2](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.2)
remains available for existing applications. The viewer column describes
the full application. Its [Pages deployment and npm releases](publication.md)
can change independently.

| Task | npm `0.1.0-alpha.2` | npm `0.1.0-alpha.3` | Hosted viewer on `main` |
| --- | --- | --- | --- |
| Display pages and load external AFP resources | `page()`, `pages()`, `resources` | Same | File picker and page controls |
| Preview selected [barcode objects](production-sheets.md#barcode-profile) | Data Matrix | Also Code 128, QR Code and PDF417 | Drawn on the page |
| Produce SVG or raster output | `printSvg()`, `raster()`, `rasterBands()`, `rasterFile()` | Same | SVG preview and browser printing |
| Export PDF | `pdf()` | Also accepts `bookmarks` | Document and group ranges with optional bookmarks |
| Convert tiled CMYK JPEGs with a local input profile | No `cmykProfile` | `openAfp(file, {cmykProfile})` | Select a trusted CMYK profile before opening |
| Read page text and source offsets | No | `text()`, `pageRange()` | [Search and locate pages](browser-rendering.md#search-page-text) |
| Browse contents, inspect fields, validate or compare jobs | UI omitted | UI omitted | [Contents](browser-rendering.md#navigate-a-print-job), [inspector](field-inspection.md) and [comparison](compare-viewer.md) |
| Preview PPML 3.0 with JPEG or PNG artwork | No | No | [Open PPML and jump to a document](ppml.md#open-a-local-job) |

Use the [Java print tools](production.md) for production workflows such as
PDF/X and PDF/VT. The npm API relies on browser DOM, canvas, font and worker
APIs. Node.js can install and type-check the package. Run rendering in the
browser, including when integrating with a server-rendered application.

## Install from npm

The README bundled with `0.1.0-alpha.3` shows a local archive for this
version. You can install it directly from the registry. In a new project
directory, pin the release and keep the lockfile with your application.

```sh
npm install --save-exact --ignore-scripts @carstenhammer/afp@0.1.0-alpha.3
npm ls @carstenhammer/afp
```

To follow a tag, check which version it selects before installing. With
the default npm configuration, `npm install @carstenhammer/afp` uses
`latest` in a new project. `npm install @carstenhammer/afp@alpha` requests
the `alpha` tag explicitly. Both tags can move. To reproduce an older
installation, use `@carstenhammer/afp@0.1.0-alpha.2` in the pinned command.

```sh
npm view @carstenhammer/afp dist-tags --json
npm view @carstenhammer/afp@latest version
npm view @carstenhammer/afp@alpha version
npm view @carstenhammer/afp@0.1.0-alpha.3 dist.integrity
```

For `0.1.0-alpha.3`, compare `dist.integrity` and the package entry in
`package-lock.json` with this SHA-512 value for the 1,154,610-byte archive.

```text
sha512-7PYT06zcB+OkK0lG8jN+Mfig8ogpjT/X7QUg3E1ao7XtwKZOimQm5F2ZJF9YUqOm+ayPXAv2I6nqZf2QvaNw+A==
```

For an offline installation, download the
[release archive](https://github.com/carstenartur/afp/releases/download/v0.1.0-alpha.3/carstenhammer-afp-0.1.0-alpha.3.tgz)
and [SHA256SUMS](https://github.com/carstenartur/afp/releases/download/v0.1.0-alpha.3/SHA256SUMS).
In the download directory, verify just the tarball before installing it.
On macOS, replace `sha256sum` with `shasum -a 256`.

```sh
file=carstenhammer-afp-0.1.0-alpha.3.tgz
awk -v file="$file" '$2 == file' SHA256SUMS | sha256sum -c - &&
  npm install --offline --ignore-scripts "./$file"
```

For all four artifacts, follow the [release checklist](publication.md#verify-a-release).
For a development checkout, see [Build the npm archive](#build-the-npm-archive).

## Show one page

The [complete HTML example](../tools/teavm/npm/README.md#display-the-first-page)
works with either version. Copy the whole installed directory into a fresh
static folder, save that example as `public/index.html` and serve it locally.

```sh
mkdir -p public/afp
cp -R node_modules/@carstenhammer/afp/. public/afp/
python3 -m http.server 8080 --bind 127.0.0.1 --directory public
```

Open [the local page](http://127.0.0.1:8080/), choose the
[two-page ticket](https://carstenartur.github.io/afp/samples/reise.afp)
and look for **Page 1 of 2** followed by `wasm` or `js`. Choose **Close**.
The page should disappear and the worker should stop. The gallery documents
are separate from the npm package.

## Use TypeScript

Both versions ship declarations at the package root. Save this example as
`preview.mts`. It keeps document fonts and image URLs alive until the host
calls `close()`. Close the previous preview before replacing it.

```ts
import {openAfp, type AfpPreview} from '@carstenhammer/afp'

export async function showFirstPage(file: File, host: HTMLElement,
                                    runtime: 'auto' | 'js' | 'wasm' = 'auto') {
  const doc: AfpPreview = await openAfp(file, {runtime})
  try {
    host.replaceChildren(await doc.page(1))
    return {
      count: doc.pageCount,
      runtime: doc.runtime,
      close() {
        host.replaceChildren()
        doc.close()
      }
    }
  } catch (error) {
    doc.close()
    throw error
  }
}
```

```sh
npm install --save-dev --save-exact --ignore-scripts typescript@5.9.3
node_modules/.bin/tsc --strict --module nodenext --target es2022 --outDir public preview.mts
```

The emitted `public/preview.mjs` still imports `@carstenhammer/afp`.
With the static copy from the previous section, use this minimal
`public/index.html` to resolve the package name in a browser.

```html
<!doctype html>
<html lang="en">
<meta charset="utf-8">
<title>AFP with TypeScript</title>
<label>AFP document <input type="file"></label>
<button disabled>Close</button>
<output aria-live="polite"></output>
<main></main>
<script type="importmap">
  {"imports": {"@carstenhammer/afp": "./afp/index.mjs"}}
</script>
<script type="module">
  import {showFirstPage} from './preview.mjs'

  const picker = document.querySelector('input')
  const close = document.querySelector('button')
  const status = document.querySelector('output')
  const host = document.querySelector('main')
  let preview

  close.onclick = () => {
    preview.close()
    preview = undefined
    close.disabled = true
    status.textContent = ''
  }
  picker.onchange = async () => {
    const file = picker.files[0]
    if (!file) return
    picker.value = ''
    picker.disabled = true
    if (preview) close.click()
    status.textContent = 'Indexing…'
    try {
      preview = await showFirstPage(file, host)
      close.disabled = false
      status.textContent = 'Page 1 of ' + preview.count + ' · ' + preview.runtime
    } catch (error) {
      status.textContent = error.message
    } finally {
      picker.disabled = false
    }
  }
</script>
</html>
```

This example allows one open operation at a time. For larger jobs, use the
[abortable picker](../tools/teavm/npm/README.md#display-the-first-page)
to cancel indexing. A bundler can resolve the bare import instead of the
import map if it also emits every worker, module and WebAssembly asset.

## Read and export a page

Page numbers start at one. Both endpoints in `pages(first, last)` and
`pdf({first, last})` are inclusive. Opening reads the index. Rendering may
still fail on a particular page. Keep live SVGs attached only while the
document is open. Process long documents with `for await` and release
each page as you go. See [memory limits](browser-rendering.md#limits)
and [raster bands](../tools/teavm/npm/README.md#raster-pages).

The following function uses the **third alpha**. Supply your own permitted
CMYK profile for tiled JPEGs. Use an embeddable static TrueType font when
PDF output needs live text. The PDF bookmark points at page 1 of the
export even when the source page is later in the AFP file.

```js
import {openAfp} from '@carstenhammer/afp'

export async function extract(file, number, cmykProfile, font) {
  const doc = await openAfp(file, {cmykProfile})
  try {
    const text = await doc.text(number)
    const {start, length} = await doc.pageRange(number)
    const pdf = await doc.pdf({
      first: number, last: number, font,
      bookmarks: [{title: 'Source page ' + number, page: 1}]
    })
    return {text, bytes: file.slice(start, start + length), pdf}
  } finally {
    doc.close()
  }
}
```

`text()` returns resolved labels in paint order, without OCR. The byte range
starts at zero-based offset `start` and covers BPG through EPG. Treat the
slice as evidence for inspection. Rendering it in isolation may fail because
the surrounding document supplies resources and context. See the [API
reference](../tools/teavm/npm/README.md#choose-an-output),
[ICC limits](browser-rendering.md#cmyk-conversion-and-jvm-comparison)
and [PDF requirements](../tools/teavm/npm/README.md#local-pdf-export).

## Build the npm archive

From a clean checkout, follow [Build the viewer](browser-rendering.md#build-the-viewer)
through `bash tools/teavm/build.sh`. Run the following in the repository
root with npm on the path.

```sh
python3 tools/teavm/check_pack.py
mkdir -p target/client
cd target/client
npm install --ignore-scripts --no-audit --no-fund ../carstenhammer-afp-0.1.0-alpha.3.tgz typescript@5.9.3
npm ls @carstenhammer/afp
```

[The pack check](../tools/teavm/check_pack.py) verifies the archive's file
list and compares its contents with source and build inputs. Record the
commit and the printed integrity value alongside the archive. Other builds
can share the same prerelease number. Install the `.tgz` in your application.
The generated `target/viewer` directory also includes the sample UI and
the gallery.

To repeat the [integration test](../tools/teavm/test_npm.py), return to the
repository root. Use the same Chromium and Python Playwright environment as
the [browser checks](browser-rendering.md#test-and-package). Set `CHROME_BIN`
if Chrome is outside the usual search path. Set `AFP_TEST_FONT` to the path
of DejaVu Sans if it is outside `/usr/share/fonts/truetype/dejavu/`.

```sh
python3 tools/teavm/test_npm.py target/client
```

The test compiles the TypeScript example, serves the installed module and
opens the generated ticket with both HTML examples. It selects JavaScript
and Wasm GC explicitly. With the third alpha, it also runs `extract()` with
a synthetic profile and checks the text, source range and PDF outline.
To exercise the second alpha, install the pinned registry release and
TypeScript in a separate client directory and pass its path to the same
test. No publishing is involved.

## Preview PPML from source

Follow [Build the npm archive](#build-the-npm-archive) on `main`. Inside
`target/client`, check the installed files before deploying. A local
archive can share its version number with a published package.

```sh
test -s node_modules/@carstenhammer/afp/ppml.mjs
grep -F 'function openPpml(' node_modules/@carstenhammer/afp/index.d.ts
```

Use the [PPML browser example](../tools/teavm/npm/README.md#ppml-image-preview-in-a-development-checkout)
with the [sample ZIP](https://carstenartur.github.io/afp/samples/muster.zip).
It has two documents covering pages 1–2 and 3. Use `job.documents` to
find the first page of a document, then call `job.page(n)` to display
its SVG. Keep the handle open while the artwork is visible.

The browser parses PPML on the main thread. Its resource map associates
relative paths with local blobs. AFP uses a separate worker and an array
of resource files. For PPML authoring, PDF export or comparisons across
formats, [use the JVM module](ppml.md#convert-a-job).

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| `text is not a function` or an option has no effect | Compare `npm ls @carstenhammer/afp` and the deployed files with the [version table](#choose-a-version). Older JavaScript can silently ignore newer options. Replace cached files together. |
| No export named `openPpml` | Install the [local build](#preview-ppml-from-source). Check the lockfile's archive path and integrity and deploy `index.mjs` and `ppml.mjs` from the same build. |
| Cannot resolve `@carstenhammer/afp` | Use the import map above, a bundler, or a relative URL to the deployed `index.mjs`. Run in a browser after the DOM exists. |
| `Cannot run AFP worker` | Use HTTPS or loopback. Keep `worker.mjs` on the same origin. Check that the server returns JavaScript MIME types for `.mjs` and `application/wasm` for `.wasm`. A page returned by a router with HTTP 200 can still be the wrong file. |
| `js` works but `wasm` fails | Check `preview.wasm` and Wasm GC support. `auto` retries initialization in JavaScript. **Both** engines use `fonts.wasm`. The ICC option additionally loads `icc.mjs` and `icc.wasm`. |
| Policy violation | Inspect the failing URL and directive. Check worker, fetch, WebAssembly, style and image rules against the [viewer policy](../tools/teavm/viewer/index.html). Move example scripts into local modules or authorize them with your site's nonce or hash. |
| Missing text, color differences or failed export | Verify the [external resources](browser-rendering.md#external-afp-resources), font mappings and input profile. A CMYK input profile and the sRGB PDF/A output intent serve different purposes. |

## Privacy and redistribution

The worker reads local inputs and requests the code it needs. Review any
third-party scripts, telemetry, error reporting and exports in the host
application. For confidential jobs, serve the package from a controlled
origin and test with synthetic data before handling customer files.

The project's original code is [MIT licensed](../LICENSE). The browser
bundle also contains components under their own licenses. Ship `LICENSE`,
`NOTICE` and `licenses/` intact. See [browser provenance](provenance.md#browser-distribution).
Check permission to use fonts, profiles and documents separately.
