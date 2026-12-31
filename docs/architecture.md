# Architecture

[Documentation](README.md) · [Developer guide](developer-guide.md) · [Rendering contracts](rendering.md)

AFP, PPML and JavaPostScript each interpret their own input. On the JVM
they meet at [Document Core](document-core.md), where a page
can replay its marks to a shared output target. For a structural check
or a list of recipients, stay with the input reader. Page pixels alone
cannot identify a recipient or recover a structured field.

## From a stream to a page

| Input | What the reader resolves | How the page reaches Document Core |
| --- | --- | --- |
| [AFP](user-guide.md) | The MO:DCA grammar emits events from structured fields. The page interpreter applies fonts, images and overlays to produce a `PageModel`. | `AfpPageReader.source` delivers each model through `DocumentPage`. Direct SVG and Java2D renderers also accept the model. |
| [PPML 3.0](ppml.md) | `PpmlJob.read` checks the XML or ZIP, validates instructions and binds scoped object references to local data. | `PpmlJob.source` uses `PpmlRenderer` to apply the page trim, placements, transforms and clips during replay. |
| [JavaPostScript](https://github.com/carstenartur/JavaPostScript) | Its interpreter runs the program against a chosen page size and instruction budget. | `PostScriptSource.stream` supplies pages directly or through an [opt-in PPML adapter](ppml.md#use-javapostscript). |

[DocumentJob](document-jobs.md#connecting-inputs-and-outputs) delivers each
page synchronously. A target can replay it to PDF, SVG or raster bands.
The target's capabilities and the job's resource limits apply during
replay. A PPML object containing AFP or PostScript must produce exactly
one page at the declared size. The surrounding PPML document determines
where to place it and which recipient receives it.

The browser has two paths. The AFP worker runs the shared Java interpreter
through TeaVM. The [PPML preview](ppml.md#open-a-local-job) parses local
XML or ZIP in JavaScript and places JPEG and PNG images in SVG. It runs
on the main thread and has no PostScript interpreter.

## AFP reader layers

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
| One page at a time | `AfpPageReader.read` | A resolved page for each callback |
| External resources | `AfpResourceLibrary.read` | Immutable fields applied in the receiving document's scope |
| Single image object | `AfpPageReader.readImage` | A decoded image without creating a page |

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

The portable API owns the `Page`, `Canvas`, `Pen` and `Sink` contracts.
`DocumentPage` replays an AFP `PageModel` without copying the display list.
AFP and JavaPostScript can each run independently. The optional PPML
module uses [shared artifacts](document-core.md) and host decoders. Keep XML,
package handling and PDFBox in the adapter. See the
[extension points and checks](developer-guide.md#verify-the-ppml-module).

The legacy `render.PageModel` types remain public for compatibility.
[RenderingArchitectureTest](../src/test/java/io/github/carstenartur/afp/render/RenderingArchitectureTest.java)
lists their allowed connections to the model package.
[Document Core architecture checks](https://github.com/carstenartur/document-core/blob/main/scripts/architecture.py)
verify the dependency boundaries and package ownership in the shared
libraries. The desktop module holds ImageIO and Java2D code. See
[provider selection](document-jobs.md#select-document-plugins) and
[PPML decoder selection](ppml.md#select-embedded-decoders).
