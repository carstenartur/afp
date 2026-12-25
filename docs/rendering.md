# Rendering architecture

The binary parser and semantic interpreter must remain independent of output backends.
The interpreter will resolve AFP resources and coordinate systems into a page display list.
PageRenderer is the initial synchronous extension interface; callers own backend lifecycle.
The initial PageModel supports text and lines in points, with a top-left origin and baseline text positioning.
It is not yet a complete fidelity model: complete font coverage, glyph positioning, images, clipping, transforms, overlays and color management remain open.
Java2D is the first backend. PDF, SVG and XSL-FO backends can be separate modules later.
Backend dependencies must not enter the parser core. License compatibility must be assessed for each adapter.
A backend must explicitly reject unsupported features rather than silently discard them.
The semantic interpreter connecting AFP events to this model is not implemented yet.

## Input adapters

DocumentReader emits resolved pages synchronously to a receiver. DocumentReaderProvider allows independent format adapters to register via Java ServiceLoader. Explicit format selection rejects missing and duplicate providers. Input ownership remains with the caller; partial output is possible on failure. AFP remains the primary implementation goal. Other input formats can be added independently. No production input adapter currently emits resolved pages; the SPI is tested using a synthetic provider.
