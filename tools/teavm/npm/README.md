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

The optional settings above request a width coordinate and the second CPAL palette. Omit both to use font defaults. Axis names contain four ASCII letters, numbers or spaces. A non-default palette needs a corresponding font palette and browser CSS support.

Supply your own File, container and close event. Pages start at 1. Pass an AbortSignal in the options to cancel indexing. Serve over HTTPS or localhost with ES modules and module workers. Keep the worker, preview, direction, fonts, colr, vector and code page modules and fonts.wasm beside index.mjs. Allow local workers, same-origin fetch, WebAssembly compilation, dynamic styles and data PNG and SVG images in your content security policy. No runtime network service or npm dependency is required.

The browser shapes horizontal and vertical Unicode text using embedded TrueType, OpenType, linked fonts and named collection members. One- and two-byte FOCA raster fonts retain their original masks. Counted Unicode mappings supply accessible labels for visible glyphs. Sectioned raster aliases dispatch on the first byte. Unmapped legacy text uses diagnostic IBM500 monospace. IOCA supports raw bilevel, gray and RGB, JPEG and CCITT Group 3 and 4 strips. FOCA Type 1 PFB, scalable GLC outlines and solid color layers become SVG paths. COLR v1 uses isolated SVG gradients, masks and blend groups. Continuous sweeps require CSS conic gradients with sRGB interpolation inside SVG foreignObject images. Two-circle radial gradients require SVG 2 focal radii. Translucent gradients and nested composites use additive blending (plus-lighter). Tested in Chromium. Other SVG viewers and print pipelines may omit sweeps. Oversized COLR graphs can fail rendering without a PNG fallback. GLC uses the original container identifier and requires the named member for collections. A page may fail after successful indexing. Use only files and fonts you have permission to display. This package does not grant font redistribution rights.

For mixed EBCDIC data, pass `{mixedFonts: [{singleByte: 2, doubleByte: 3}]}` as the second argument to openAfp, replacing 2 and 3 with local font IDs. Shift-out and shift-in then switch between the two fonts. Complete each shifted run before changing fonts or ending the text object. Omit the option for fixed-width codes.

Portions of this software are copyright © 2025 The FreeType Project (www.freetype.org). All rights reserved.

Original AFP sources are MIT licensed. Retain LICENSE, NOTICE and licenses/ with redistributed bundles. See [the browser guide](https://github.com/carstenartur/afp/blob/main/docs/browser-rendering.md).
