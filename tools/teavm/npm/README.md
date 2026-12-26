# AFP browser preview

Experimental local viewer for a subset of IBM AFP. The file stays in a dedicated browser worker. Open a file from a user-controlled file picker and render one page at a time.

```js
import {openAfp} from '@carstenhammer/afp'

const preview = await openAfp(file)
try {
  container.replaceChildren(await preview.page(1))
  await waitForClose()
} finally {
  container.replaceChildren()
  preview.close()
}
```

Supply your own File, container and close event. Pages start at 1. Pass an AbortSignal in the options to cancel indexing. Serve over HTTPS or localhost with ES modules and module workers. Keep the worker, preview and code page modules beside index.mjs. Allow local workers and data PNGs in your content security policy. No runtime network service or npm dependency is required.

The browser shapes horizontal Unicode text using embedded single-face TrueType or OpenType resources. Legacy text uses diagnostic IBM500 monospace. Raw bilevel, gray and RGB IOCA images are supported. Compressed images, FOCA raster fonts, collections and explicit glyph chains need the full Java backend. A page may fail after successful indexing. Use only files and fonts you have permission to display. This package does not grant font redistribution rights.

Original AFP sources are MIT licensed. Retain LICENSE, NOTICE and licenses/ with redistributed bundles. See [the browser guide](https://github.com/carstenartur/afp/blob/main/docs/browser-rendering.md).
