# Rendering contracts

[Documentation](README.md) · [Architecture](architecture.md) · [Document jobs](document-jobs.md)

An AFP page is delivered synchronously to a `PageRenderer`. Coordinates in
`PageModel` are points measured from the top left. Positive Y runs down
the page. Text coordinates locate the baseline. Paths carry segments,
and decoded images use straight-alpha pixels.

## Selecting an adapter

Use `new AfpPageReader()` for a strict reader. Provide [font mappings and
external resources](user-guide.md#supply-an-afp-resource-library) for jobs
that need them. `DocumentReaders.forFormat("afp")` discovers the registered
provider through `ServiceLoader`. Unknown and duplicate providers fail explicitly.

| Output | API | Lifetime and trade-offs |
| --- | --- | --- |
| [SVG](../examples/RenderAfp.java) | `SvgRenderer` | Create one writer per page. Native glyphs become paths or masks. Mapped logical text can remain text. |
| Desktop graphics | `Java2DRenderer` | The caller configures scaling and quality and disposes the supplied `Graphics2D` context. |
| [Repeated raster pages](rendering-performance.md) | `RasterRenderSession` | Reuse a session within its pixel limit. Account separately for copies retained by the caller. |
| [PDF and PDF/A-2b](pdf.md) | `PdfDocument` | Finish after the last page. Supply an embeddable font for live text and a verified sRGB profile for archival output. |
| [Portable output](document-jobs.md) | `DocumentJob` and a target | Use the same sink interfaces for AFP and JavaPostScript. Choose per-page SVG or bounded raster strips as needed. |
| [Text extraction](../tools/docling/README.md) | Local Docling adapter | Uses resolved marks with optional reading order, table detection and image embedding. Outlined glyphs have no searchable source text. |

## Backend behavior

`PageModel.rotated` composes transforms for marks and clips around a
page-space pivot. The viewport stays fixed. A rotation may therefore
move part of the drawing outside the visible page.

The caller owns streams and output contexts. A failure can occur after
earlier page callbacks. Stage the complete job before publishing its
output. Check fonts, colour conversion and object placement against a
reference for the intended printer or document family.

## Desktop boundary

Use `RasterImages.toBufferedImage(image)` for Java2D. The display list
compiles without `java.desktop`. `SvgWriter` accepts a PNG encoder for
raster marks. `SvgRenderer` supplies the desktop implementation. The
[browser build](browser-rendering.md#build-the-viewer) compiles the
portable subset separately.
