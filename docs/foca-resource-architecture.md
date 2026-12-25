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

No external font binaries or specification text are redistributed. The implementation below covers a subset of this design.

## External raster resources

The caller supplies complete standalone FOCA resources as streams. The reader
joins CPI and FNI by GCGID, resolves FNM offsets across FNG boundaries and
places transparent masks via the existing positioned image mark. No system
font or Unicode conversion participates in this path. SVG embeds PNG masks,
so these marks do not provide selectable text.

```java
var font = FocaRasterFont.read(characterSetStream, codePageStream);
var reader = AfpPageReader.withRasterFonts(
        Map.of(font.key(), font, font.alias(codedFontStream), font),
        DocumentLimits.DEFAULT);
reader.read(documentStream, renderer);
```

For direct MCF pairs omit the alias entry. The caller closes the streams.
Load only trusted mappings and reuse the immutable font across reads. Each
font is limited to 16 million decoded pixels. Each visible placement counts
against the per-read pixel budget.

The initial profile uses 8-byte names without triplets, 80-byte FND,
22-byte FNC, variable boxes of whole-byte width, fixed 240/300 dpi metrics,
nonnegative baseline offsets, one zero-degree orientation, SBCS and unscaled
aliases. FND and FNP are checked structurally only. Inline font envelopes,
outline fonts, double-byte sections and rotation remain open. Tests use an
original synthetic mask. Independent font files are needed to verify actual
printer parity. The FOP fixtures have external references only.

See AFPC-0007-06, printed pages 125–164 and 168–174, for envelope, index,
pattern, orientation and positioning fields.
