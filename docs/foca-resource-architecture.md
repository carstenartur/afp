# Native FOCA resource architecture

Reference: AFP Consortium, Font Object Content Architecture Reference, edition 06, printed pages 111–114 and 132: https://afpcinc.org/wp-content/uploads/2016/08/FOCA-Reference-Font-Object-Content-Architecture-Reference.pdf

## Proposed boundaries

- Parse coded font objects into named character-set/code-page references and explicit scaling/section metadata.
- Parse code pages into code-point to graphic-character-ID mappings, retaining flags and default-character metadata.
- Parse character sets into glyph metrics and eventually glyph shapes indexed by graphic-character ID.
- Resolve these independently of document parsing, with explicit resource scope and bounded input.
- Keep Unicode mapping distinct from glyph identity: a Java Charset alone cannot represent arbitrary FOCA glyph mappings.
- Preserve the existing external FontResource API as a compatibility adapter, not as evidence of native glyph fidelity.
- Reject unsupported sections, flags, encodings and scaling rather than silently substitute a system font.

## Delivery sequence

1. Strict single-byte resource parsing with original synthetic fixtures.
2. Resolve named resource pairs and coded-font aliases.
3. Join code-page entries with glyph metrics; validate units and orientation.
4. Introduce a glyph-aware display-list representation before claiming native rendering fidelity.
5. Extend both SVG and Java2D backends with explicit glyph rendering.
6. Verify against independent documents and record unsupported cases.

No external font binaries or specification text are redistributed. This document describes a proposed design, not implemented FOCA support.

## Batch verification

The shared ANTLR parser now exposes standalone code-page grammar entry points. The CPC/CPI reader uses the shared parser; complete resource semantic resolution remains pending. The batch requires compilation and regression verification before merge.
