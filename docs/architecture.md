# AFP architecture

A standalone MIT-licensed Java library for Advanced Function Presentation.

The initial layer reads and writes raw MO:DCA structured fields incrementally. Unknown field identifiers and uninterpreted bodies are preserved. Semantic validation, extension and segmentation handling, resource resolution, text and image decoding, rendering and document generation are future layers, not current capabilities.

Reference: [MO:DCA Reference AFPC-0004-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf).

Implementation must be independently derived from specifications. Historical GPL sources must not be copied into this repository. Tests should include independently constructed byte fixtures, malformed inputs and later complete synthetic documents.

Build with Java 25 and Maven: `mvn verify`.
