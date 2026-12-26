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

Supply your own File, container and close event. Pages start at 1. Pass an AbortSignal in the options to cancel indexing. Serve over HTTPS or localhost with ES modules and module workers. Keep the worker, preview, direction and code page modules beside index.mjs. Allow local workers and data PNGs in your content security policy. No runtime network service or npm dependency is required.

The browser shapes horizontal Unicode text using embedded TrueType, OpenType, linked fonts and named collection members. Single-byte FOCA raster fonts use their original masks. Unmapped legacy text uses diagnostic IBM500 monospace. IOCA supports raw bilevel, gray and RGB, JPEG and CCITT Group 3 and 4 strips. FOCA Type 1, explicit glyph chains and vertical OpenType layout need the full Java backend. A page may fail after successful indexing. Use only files and fonts you have permission to display. This package does not grant font redistribution rights.

Original AFP sources are MIT licensed. Retain LICENSE, NOTICE and licenses/ with redistributed bundles. See [the browser guide](https://github.com/carstenartur/afp/blob/main/docs/browser-rendering.md).
