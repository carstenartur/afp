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

Both readers use the same MO:DCA grammar and FormResources. The scanner
counts original bytes before normalizing envelopes, preserving browser seek
offsets. A named text overlay stores fields, not glyphs. This permits later
font definitions in the resource group. Each inclusion replays a bounded
sequence with a fresh environment and font mapping table. The enclosing
page retains its own units, mappings and display list. The profile allows
one overlay mapping per MPO field, zero-offset IPO and default page placement.
Medium maps are checked by name. Physical finishing, copy selection and
duplex scheduling are outside logical page rendering.

MatrixBarcode supports unrotated numeric Data Matrix ECC 200 symbols with
one square data region, explicit dimensions (10 through 26 modules) and
explicit module width. ZXing Core 3.5.3 performs codeword encoding, error
correction and placement. Both backends receive the same filled vector path.
The implementation follows [BCOCA AFPC-0005-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/bcoca-reference-10.pdf)
and [PTOCA AFPC-0009-04](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ptoca-reference-04.pdf).
