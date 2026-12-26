# Architecture

AFP is a standalone MIT-licensed Java library. Its three entry points answer different questions about the same input.

```mermaid
flowchart TD
    A[InputStream] --> B[StructuredField]
    B --> C[AfpParser and ANTLR grammar]
    C --> D[AfpListener events]
    D --> E[AfpPageReader]
    F[Caller font library] --> E
    E --> G[Page environment and resource resolution]
    G --> H[Text and image interpreters]
    H --> I[PageModel in points]
    I --> J[SVG]
    I --> K[Java2D]
    I --> L[Application receiver]
```

## Framing and structure

StructuredField preserves uninterpreted bodies and header values. Its writer can round-trip complete raw fields. AfpParser translates field identifiers into grammar tokens, disables parse tree construction and dispatches events synchronously. An unknown field can be preserved at the framing layer and still be rejected during semantic interpretation.

## Semantic state

AfpPageReader creates a new resource scope and budget per read. Print-file resources outlive pages. Page-local IDs resolve to physical fonts, FOCA resources or explicit application mappings. Each text object owns its cursor, pending PTOCA bytes and paragraph state. At EPT the parser checks for unfinished controls and flushes pending text. Completed pages are delivered synchronously.

A caller can reuse a trusted FontLibrary. Its input byte budget is separate from document limits. Page streaming does not guarantee bounded memory for an arbitrarily large single page or for a receiver that retains every page.

## Output and evolution

The neutral model carries geometry, paint and positioned marks. A renderer consumes resolved data without looking up AFP resources. The architecture test checks package dependencies at the class-file level. See [rendering](rendering.md) for backend contracts and [developer guide](developer-guide.md) for test entry points.

## Form resources and barcodes

AfpPageReader and the indexed PreviewReader share PageInterpreter for
page lifecycle, geometry, IOCA field dispatch, barcode decoding and overlay
replay. Each adapter supplies font bindings and an image decoder. Font
resolution, text shaping, image resource lookup and input indexing still
depend on the adapter. The browser scanner counts source bytes before
normalizing envelopes so page offsets remain valid.

FormResources retains named overlay fields until use, allowing later font
definitions. Each inclusion replays a bounded sequence with fresh bindings
and restores the enclosing environment even on failure. The supported
overlay body combines presentation text, inline images, image references
and Data Matrix objects. The page budget covers repeated expansion.

The supported MPO groups consist of an eight-byte resource name (FQN
type 84) and a page overlay local ID in either order. Up to 254 such groups
fit a mapping field. IPO references the name. Signed offsets use the
including page's X and Y units and exclude the retired value −1. Rotation
is clockwise about the overlay origin in multiples of 90 degrees. Outer
placement applies to the marks and their clip paths. IPO triplets and
printer exception reporting for marks outside the sheet remain unsupported.
See MO:DCA Reference AFPC-0004-10, figure 29 and pages 222–223 and 294–295.

Medium maps are checked by name. Physical finishing, copy selection and
duplex scheduling are outside logical page rendering.

MatrixBarcode supports unrotated numeric Data Matrix ECC 200 symbols with
one square data region, explicit dimensions (10 through 26 modules) and
explicit module width. ZXing Core 3.5.3 performs codeword encoding, error
correction and placement. Both backends receive the same filled vector path.
The implementation follows [BCOCA AFPC-0005-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/bcoca-reference-10.pdf)
and [PTOCA AFPC-0009-04](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ptoca-reference-04.pdf).

## External resources, page segments and graphics

AfpResourceLibrary parses each resource stream through a separate grammar entry point.
The collector bounds field count and encoded size. It encloses standalone named
resources in a temporary group. Both readers apply the immutable fields before
the document and use the same resource budgets as for inline resources.
PreviewIndex resets only the source offset after loading the external fields.
The browser passes file slices through the worker and keeps page offsets relative
to the original document.

FormResources retains BPS/EPS sequences by eight-byte name. MPS validates
optional hard mappings. IPS also permits unmapped soft segments. PageInterpreter
replays each object in the including environment. OBP reference system 0 selects
the IPS point and 1 selects the page or overlay origin. Segment object offsets
must be zero. Nested overlay transforms also move existing clip paths.
See MO:DCA Reference AFPC-0004-10, figure 30 and pages 224, 296 and 302–304.

GocaReader implements a bounded subset of AFP GOCA Reference AFPC-0008-03.
It joins fragmented GADs, reads 16-bit GPS coordinates, flips the Y axis and
clips at the object window. GSAP maps circular arcs to ellipses. Cubic pieces
span at most 45 degrees for arcs. Fillets use one affine cubic approximation
per quarter-ellipse, tangent at intermediate midpoints. Adjacent line,
relative line, fillet and Bézier orders at current position share one path
so joins and dash phase survive order boundaries. The standard line types,
custom 8.8 dash pairs, caps and joins flow through PageModel.Stroke.
An invisible line advances the cursor. SCD set 0x11 selects normal width
in 1/1440 inch. Without a positive value the device profile applies,
defaulting to one GPS unit for compatibility. Fill rules
carry through PageModel to Java2D and SVG. Supported orders include current
position, RGB, black-only CMYK, integral and fractional widths, line strings,
square boxes, simple filled areas, cubic Bézier curves, full and partial arcs.
Unsupported orders fail explicitly. The implementation accepts compact
readAFP fixture descriptors and the legacy F7 subset marker from Apache FOP.
Each graphics object has a 4 MB encoded limit and shares the outline budget.
