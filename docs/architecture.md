# Architecture

[Documentation](README.md) · [Developer guide](developer-guide.md) · [Rendering contracts](rendering.md)

Choose the lowest layer that answers your question. A field reader can
preserve an unrecognised record. The parser needs enough information to
validate its place in a document. Rendering also needs the referenced
fonts, overlays and image data.

| Input or task | Entry point | Result |
| --- | --- | --- |
| Any complete structured field | `StructuredField.read` | Identifier, flags, reserved bytes and body |
| Document nesting | `AfpParser.parse` | Synchronous structural events |
| Print-file checks for writers | [AfpValidator.validate](validator.md) | Bounded report with field and parameter offsets, rule references and suggested corrections |
| Field diagnostics and metadata | [AfpScanner and AfpMetadata](field-inspection.md) | Physical fields, optional validation, bounded recovery and logical attributes |
| One document at a time | `AfpPageReader.read` | A resolved page for each callback |
| External resources | `AfpResourceLibrary.read` | Immutable fields applied in the receiving document's scope |
| Single image object | `AfpPageReader.readImage` | A decoded image without creating a page |

## From a stream to a page

```mermaid
flowchart TD
    A["Input stream"] --> B["Structured fields"]
    B --> C["MO:DCA grammar"]
    C --> D["Listener events"]
    D --> E["Page interpreter"]
    F["Fonts and resources"] --> E
    E --> G["PageModel in points"]
    G --> H["SVG and Java2D"]
    G --> I["Application callback"]
    G --> J["DocumentPage"]
    J --> K["Document Core"]
    L["JavaPostScript adapter"] --> K
    K --> M["PDF and PDF/A-2b"]
    K --> N["SVG and raster bands"]
```

[Portable document jobs](document-jobs.md) connect both interpreters to PDF and banded raster output with shared limits.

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
and supported barcode objects. The page budget covers repeated expansion.

The supported MPO groups consist of an eight-byte resource name (FQN
type 84) and a page overlay local ID in either order. Up to 254 such groups
fit a mapping field. IPO references the name. Signed offsets use the
including page's X and Y units and exclude the retired value −1. Rotation
is clockwise about the overlay origin in multiples of 90 degrees. Outer
placement applies to the marks and their clip paths. IPO triplets and
printer exception reporting for marks outside the sheet remain unsupported.
See MO:DCA Reference AFPC-0004-10, figure 29 and pages 222–223 and 294–295.

A standalone form map can provide named medium maps. The reader
checks the inner form name separately from its resource wrapper and
validates form environment pairs. Legacy PGP-1 positioning supports
the default origin. Comment-only page segments carry no visible marks.

The logical renderer checks medium map references by name. A separate
[sheet planner](production-sheets.md) resolves a one-up subset of media,
copies and front/back placement. Unsupported physical controls stop planning
without changing how existing documents are read.

MatrixBarcode supports selected Code 128, Data Matrix ECC 200, QR and PDF417
objects. ZXing Core 3.5.3 encodes the content. Both backends receive filled
vector paths. Check the [barcode profile](production-sheets.md#barcode-profile)
for supported options, character sets, rotations and quiet zones.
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

Standalone BIM–EIM objects use the document image decoder and budget.
The [explicit recovery path](rafptor-comparison.md#reader-changes)
handles one bounded, malformed bilevel layout. The ordinary reader
continues to reject missing or zero-length data.

GocaReader implements a bounded subset of AFP GOCA Reference AFPC-0008-03.
It joins fragmented GADs, reads 16-bit GPS coordinates, flips the Y axis and
clips at the object window. GSAP maps circular arcs to ellipses. Cubic pieces
span at most 45 degrees for arcs. Fillets approximate each affine quadrant with one or two cubic
pieces, tangent at intermediate midpoints. Adjacent line,
relative line, fillet and Bézier orders at current position share one path
so joins and dash phase survive order boundaries. The standard line types,
custom 8.8 dash pairs, caps and joins flow through PageModel.Stroke.
An invisible line advances the cursor. SCD set 0x11 selects normal width
in 1/1440 inch. Without a positive value the device profile applies,
defaulting to one GPS unit for compatibility. Fill rules
carry through PageModel to Java2D and SVG. Supported orders include current
position, indexed and process colors, integral and fractional widths, line
strings, rounded boxes, filled areas, cubic Bézier curves, full and partial arcs.
Unsupported orders fail explicitly. The implementation accepts compact
readAFP fixture descriptors and the legacy F7 subset marker from Apache FOP.
Each graphics object has a 4 MB encoded limit and shares the outline budget.

### Shared graphics interpretation

GocaMapping implements the four MGO mappings of AFPC-0004-10 pp. 273 and
360–362. It resolves OBP origin in page units, content offsets in object
units and graphics dimensions in GPS units. PageModel stores the oriented
clip independently from the content transform. The clip covers the
intersection of the object and mapped window. Embedded image pels have a
separate physical size and bypass MGO scaling. In the absence of an image
resolution the preview uses page measurement units as device pels.
Rotations use clockwise degrees and minutes with orthogonal axes.

GocaReader compacts appended segment payloads before parsing orders, so a
split may occur inside an order or image row. New chained segments start
from GocaDefaults and reset the custom pattern dictionary. Unchained
segments are skipped. The parser enforces prolog termination. GocaShapes
constructs paths. GocaColor maps named colors, 8-bit RGB, CMYK and D50 Lab
to sRGB for preview. GocaText handles current and given positions, character
cell size, direction and angle. The JVM and TeaVM adapters supply decoders.
The cell method places one code point at a time. It does not shape complex
scripts.

GocaPatterns builds either bounded bitmap tiles or affine gradients.
PageModel.Fill is consumed by both Java2D and SvgWriter. SVG definitions
are scoped by the browser for each inserted page, including repeated views
of the same page. Repeated tiles and gradient stops are charged against
the raster and outline budgets. See [coverage and limitations](user-guide.md#graphics-coverage).

## Portable page replay

The [PDF design and tests](pdf.md) exercise a second input adapter.
The portable document-core API owns the Page, Canvas, Pen and Sink contracts.
DocumentPage replays an AFP PageModel without copying the display list.
JavaPostScript supplies PostScriptPage. Both consume the
[standalone core](../document-core/README.md). Neither interpreter depends on the other. The legacy
render.PageModel types remain public for compatibility. Their existing
model package exceptions have not been extended. An architecture test
checks the portable packages for dependencies on either input format, desktop
graphics and browser bindings. The desktop package holds ImageIO and Java2D code.
