# Rendering contracts

The AFP adapter emits a PageModel through a synchronous PageRenderer callback. The model uses a top-left origin, points and downward-positive Y. Text coordinates refer to the baseline. Paths use model segments. Image marks carry straight-alpha pixels.

## Selecting an adapter

Use `new AfpPageReader()` for a strict reader or configure explicit mappings. `DocumentReaders.forFormat("afp")` discovers the registered provider through ServiceLoader. Unknown and duplicate providers fail explicitly. Callers own streams and output contexts.

## Backend behavior

- Create one SvgRenderer per page and writer. Each call creates a standalone SVG. Native glyphs become paths or masks, while explicitly mapped logical text can remain text.
- Java2DRenderer draws to a caller-supplied Graphics2D. Configure scaling and quality before rendering. Dispose the caller-owned context when finished.
- RasterRenderSession supports repeated rendering under a pixel limit. See [performance notes](rendering-performance.md) for the measured workloads.
- PageModel.rotated composes transforms for marks and clips around a page-space pivot. The viewport stays fixed.

A failure can occur after earlier page callbacks. Stage output before publishing a complete job. Glyph paths do not retain searchable source text. Unsupported color, compression, font and positioning features require validation against the intended printer or reference renderer.


## Desktop boundary

Use `RasterImages.toBufferedImage(image)` for Java2D. The deprecated instance method on PageModel.Image was removed so the display list compiles without java.desktop. Recompile callers after changing that invocation. SvgWriter accepts a PNG encoder for raster marks. SvgRenderer supplies the desktop implementation. See the [local preview](browser-rendering.md) for a build that enforces the module boundary.
