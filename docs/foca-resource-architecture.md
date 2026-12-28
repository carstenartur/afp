# Font resources and text rendering

[Documentation](README.md) · [Java font setup](user-guide.md#supply-fonts-and-select-a-language) · [Browser resources](browser-rendering.md#external-afp-resources)

An AFP job can refer to a printer font by name, supply its own glyphs or
ask the reader to lay out Unicode text. Identify the resource type before
choosing a decoder. The same bytes can produce different text with a
different code page.

| What the job supplies | Where to start | What the renderer receives |
| --- | --- | --- |
| A FOCA character set and code page | [External raster resources](#external-raster-resources) | Positioned glyph masks |
| A named resource inside the print file | [Print-file resources and orientation](#print-file-resources-and-orientation) | Native raster masks or Type 1 outlines |
| An embedded TrueType or OpenType font | [Embedded fonts](#embedded-truetype-and-opentype) | Glyph geometry from the selected physical font |
| A reference to a locally available Unicode font | [External font libraries](#external-font-libraries) | Glyphs from an explicitly supplied font or collection |
| Unicode text that needs shaping | [Unicode complex text](#unicode-complex-text) or [HarfBuzz](#harfbuzz-uct-engine) | Positioned glyphs in visual order |
| An external name and a known text encoding, without the original font | [Application mappings](user-guide.md#supply-fonts-and-select-a-language) | Logical text with application-supplied metrics |

For variable fonts and color glyphs, see [axes and palettes](#variable-instances-and-color-layers)
and [color rendering](#advanced-color-glyphs). Check [browser support](browser-rendering.md#mixed-foca-text)
separately. The JVM and browser have different shaping and font-loading facilities.

## How a page selects a font

1. **Identify the reference.** A Map Coded Font (MCF) group associates a
   page-local ID with a coded font name or a character set and code page.
   `CodedFontMapping.readReferences` preserves this distinction. The latter
   pair uses the key `characterSet/codePage` in application maps.
2. **Resolve the resource.** The page reader tries inline FOCA resources,
   then supplied raster fonts, then a named `FontResource` for unrotated
   logical text. It rejects duplicate local IDs and unresolved names.
   [Map Data Resource](#embedded-truetype-and-opentype) handles Unicode fonts.
3. **Choose the output you need.** A raster mask or glyph path preserves
   the drawn shape. Searchable text requires a text mapping. A Java
   `Charset` alone cannot reproduce arbitrary printer glyphs or their metrics.

The [Latin font check](external-afp-corpus.md#latin-font-check) illustrates
why the font name alone is insufficient. Code pages 273 and 500 both
resolved all 191 graphic identifiers in the comparison. Interpreting the
same German text bytes under the wrong mapping changed the rendering.

The [FOCA reference, edition 06](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/foca-reference-06.pdf)
describes the resource structures. Font data and specifications keep their
own licensing terms. The repository distributes neither the original font
binaries nor copies of the specifications.

## External raster resources

Provide the character set and code page as complete, separate streams.
The example also registers a coded font alias for jobs that reference the
pair by a single name.

```java
var font = FocaRasterFont.read(characterSetStream, codePageStream);
var reader = AfpPageReader.withRasterFonts(
        Map.of(font.key(), font, font.alias(codedFontStream), font),
        DocumentLimits.DEFAULT);
reader.read(documentStream, renderer);
```

For a direct MCF pair, use `Map.of(font.key(), font)` without the alias.
The caller closes the streams. Load only trusted mappings and reuse the
immutable font across reads. Each font is limited to 16 million decoded
pixels. Each visible placement counts against the per-read pixel budget.

The reader joins code page index (CPI) and font index (FNI) entries by
graphic character global identifier (GCGID). It resolves font pattern map
(FNM) offsets across Font Patterns (FNG) fields and places transparent
masks without a system font or Unicode conversion. SVG embeds PNG masks,
so these marks do not provide selectable text.

### Code widths and Unicode mappings

The supported raster profile uses 8-byte names without triplets, 80-byte FND,
22-byte FNC, variable boxes of whole-byte width, fixed 240/300 dpi metrics,
nonnegative baseline offsets, up to four orthogonal strikes, fixed-width code pages and unscaled
aliases. FND and FNP are checked structurally only. The raster profile excludes kerning data.

The shared parser reads 10-byte and 11-byte CPI groups, checks the CPD encoding scheme when specified and preserves the high byte of every double-byte code. Inline CFI sections 0x41 through 0xFE select a raster pair using the first byte. Section zero selects a single pair, including double-byte Type 1 outlines. The standalone alias helper accepts only a single pair. For fixed-width rendering each TRN must contain whole codes. The [browser mixed-font option](browser-rendering.md#mixed-foca-text) additionally supports EBCDIC shift-out and shift-in across adjacent TRNs.

For formats 0xFE and 0xFF the code width is one or two bytes respectively. Each CPI entry then carries a one-byte count and that many big-endian four-byte Unicode scalars. The parser rejects truncated sequences, surrogate values, values above U+10FFFF and duplicate codes. FocaCodePageResource.unicode returns the ordered string for a code. Zero count means no mapping. An optional four-byte CPC default applies only to codes without an entry.

See [FOCA Reference 06](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/foca-reference-06.pdf), printed pages 130–142.

Unit tests use an original synthetic mask. The generated FOP fixtures
with external references exercise name resolution. The separate
[external resource checks](external-afp-corpus.md#external-resource-and-cmyk-checks)
cover selected original files. None of these checks establishes printer parity.

See AFPC-0007-06, printed pages 125–164 and 168–174, for envelope, index,
pattern, orientation and positioning fields.

## Print-file resources and orientation

`AfpPageReader` accepts a resource group (BRG) before the documents.
Each Begin Resource (BRS) wrapper supplies the name used for lookup.

| BRS type | Resource |
| --- | --- |
| `0x40` | Font character set |
| `0x41` | Code page |
| `0x42` | Coded font |

The inner begin and end names must match each other. Resource-local sequence
numbers and descriptive NOPs do not change the font. An incomplete inline
pair fails at resolution. Caches last for one read. Encoded fields count
against the document byte limit. Raster decoding and placements consume pixels.

### Type 1 outlines

For Type 1 outlines the supported subset of AFPC-0007-06 (printed pages
146–168) uses one filled PFB in FNG, ASCII FNN names, 1000 relative units
and the FND nominal size or a mapped height from MCF triplet X'1F'.
The supported 20-byte descriptor supplies height in twentieths of a point with
default width. The face cache includes that height. FNI supplies advances. FontBox applies the Type 1
charstrings and the reader transforms paths with the font matrix. The
default per-read limit of one million path segments counts decoding and placement.
Both renderers receive the same positioned geometry. The Type 1 profile accepts one zero-degree FNO group or four ordered orthogonal groups. It uses zero-degree metrics and rotates during placement.

## Character rotation and text axes

The reader distinguishes three settings in an MCF group.

| Triplet | Meaning | Supported values |
| --- | --- | --- |
| `0x25` | Resource section number | Explicit default zero |
| `0x1D` | Legacy text axes | Inline 0° and baseline 90° |
| `0x26` | Character rotation | Orthogonal rotation with matching native metrics |

Each may occur at most once in a group. The [Rafptor comparison](rafptor-comparison.md#interpreting-the-three-pdfs)
shows a case with both default section and legacy text axes.

For character rotation, the raster
reader selects the matching FNO group and uses bits 0–2 of its flags
to select the FNI table (AFPC-0007-06, pp. 168–172). A missing strike
fails explicitly. The mask already has the requested orientation.

PTOCA STO independently sets the inline and baseline directions. All
eight orthogonal axis pairs preserve the physical point when both
coordinates are known. Reversing baseline progression leaves the glyph
upright relative to the inline axis. See PTOCA Reference, edition 03,
STO, figures 12–13. Arbitrary angles are available through the Java API
without extending the on-wire STO syntax.

```java
reader.read(input, page -> renderer.render(
        page.rotated(33.5, page.width()/2, page.height()/2)));
```

This rotates all marks and clips clockwise in a fixed viewport.
PtocaTextInterpreter.rotation(degrees, pivotX, pivotY) sets a free text
transform before positioning a run. Coordinates are in points.

## Embedded TrueType and OpenType

The supported FOP 2.11 profile carries single TrueType or OpenType/CFF
objects in BRS/BOC/OCD/EOC/ERS. MDR maps the Unicode resource name to
a page-local identifier and size in twentieths of a point. The reader
uses Java's physical font API for UTF-16BE TRN code points, horizontal
advances and contours. It never registers the font globally. See
*Using OpenType Fonts in an AFP System*, font referencing and mapping.

### Collections, linked fonts and vertical writing

The BRS parser distinguishes single fonts (OID suffix 51) from collections
(53). A collection contains up to 256 members. FQN 6E identifies a member
by its full name. FQN 7E adds a direct link to the preceding base
font. Resource lookup occurs at MDR time, allowing forward references.
Each code point uses the first covering physical font, base first, in BRS
order. Duplicate base names, missing direct links and missing characters
are errors. Links are direct. The reader does not follow nested links. See MO:DCA Reference 09, BRS,
pp. 160–161.

TRN supports MDR rotations 0, 90, 180 and 270 degrees. Vertical placement
uses vhea/vmtx advances, including shared advance entries. VORG supplies
the default origin and glyph overrides when present. Otherwise the top
bearing and outline bounds locate the origin. Missing vertical metrics
are rejected. The vertical glyph is selected before measuring or drawing it. The
GSUB reader prefers vrt2 over vert, using the default language of DFLT,
then hani, kana or latn if unavailable. It supports single substitutions
(formats 1 and 2), both coverage formats and extension wrappers.
For explicit language selection, use OpenType script and language tags.

```java
var japanese = reader.withOpenTypeLanguage("hani", "JAN");
var simplifiedChinese = reader.withOpenTypeLanguage("hani", "ZHS");
```

This selects a LangSys for Unicode TRN and applies locl before the
vertical feature. Missing languages fall back to the script default.
For shaped UCT the reader can replace localized BMP letters with glyph
outlines in Java TextLayout. This covers regional Han forms. Java still
controls surrounding bidirectional layout and complex shaping. Do not
assume general language-specific shaping of supplementary characters
or joining scripts.

TRN context spans one run in a single physical font. Contextual and
chained contextual formats 1–3, reverse chaining, multiple substitution
(type 2, nonempty output) and ligatures (type 4) are supported. Metrics
follow the resulting glyph sequence. A resized run is limited to 65,536
glyphs. Nested lookups have depth and work limits. Glyph filtering flags
and empty replacement sequences are outside the profile.
See [OpenType GSUB](https://learn.microsoft.com/en-us/typography/opentype/spec/gsub).

### External font libraries

```java
var library = FontLibrary.load(List.of(ttfPath, collectionPath), DocumentLimits.DEFAULT);
var reader = new AfpPageReader().withFontLibrary(library);
reader.read(input, renderer);
```

Load only trusted files. Library construction bounds the total encoded
bytes separately from the per-document budget. The immutable index is
reusable. The reader checks inline names before consulting the index
for either a base font or a direct link. Resource names never become
paths. No directory search or global font registration takes place.
Unicode and Windows Unicode name-table records with name ID 4 supply
localized full names. Matching is case-sensitive after NFC normalization.
Ambiguous names are rejected. Embedded collection members still require
a corresponding BRS identifier.

### Unicode complex text

Each UCT version 1 control consumes exactly CTLNGTH
bytes. For horizontal zero-degree Unicode fonts, NFC normalization and
Java TextLayout provide bidirectional layout and shaping. Supported
BIDICT values are 02, 04, 05 and 12 with GLYPHCT 01 (hex). Disabling
both controls with 20 uses TRN. The reader supports paragraph reset,
cursor preservation and alternate RTL positions. AfpPageReader shapes adjacent compatible UCT controls together across
PTX boundaries in the same text object. Equal direction and flags,
enabled shaping, and ordinary cursor advance are required. The run is
limited to 64 KiB of UTF-16BE. Each sequence must be valid on its own.
An intervening control, a change in settings or the end of the text
object flushes pending text. Individual low-level PtocaReader callbacks
remain per sequence. Direct PtocaReader.read calls require self-contained input. See PTOCA
Reference 03, UCT, pp. 114–119.

CI uses system Noto Sans CJK and DejaVu Sans with generated resource
fields. A separate test inserts UCT into a FOP-generated document.
The FOP job deletes temporary documents before uploading the separate
reference corpus. No font files are included in this repository.

FontBox is a separate Apache-2.0 Maven dependency. Preserve its LICENSE
and NOTICE when redistributing it. Java CI uses the system package
fonts-urw-base35 for the optional local Nimbus Sans test. The test builds
its synthetic FOCA wrapper in memory. No URW font or derived AFP fixture
is distributed. Check rights separately before sharing output derived
from input fonts. Independent printer comparisons remain outstanding.

### Glyph layout control

Within a text object, AfpPageReader buffers up to 1 MiB per chained
sequence. PTX boundaries may split a prefix, a control header, its
parameters or the trailing UCT data. An incomplete chain fails at EPT.
GLC accepts one or more chained GIR/GAR groups,
optional GOR per group and an optional final UCT. That UCT is metadata
and is not drawn. Glyph positions are relative to the chain origin.
Only IADVNCE moves the final cursor. Missing groups, mismatched counts,
wrong font identifiers and invalid glyph IDs fail before any marks from
the chain are published. Explicit IDs bypass character substitution.

The first GLC in a text object must identify the font. Later GLCs can
reuse the previous reference. Collection members also require a full
name. Resolution is limited to the active base font and its direct links.
The identifier uses the MO:DCA content fingerprint and length with
unspecified supplier and customer IDs. This protocol checksum does not
authenticate fonts. See MO:DCA Reference 09, pp. 637–638 and PTOCA
Reference 03, pp. 59–66.

## HarfBuzz UCT engine

[Enable native shaping](user-guide.md#shape-complex-unicode-text-with-harfbuzz) to use the font's GSUB, GPOS and GDEF behavior through HarfBuzz. This mode replaces the per-letter Java localization adapter for UCT. It can select language-specific shaping across a run, including supplementary characters. Java's default mode remains available without JNA.

1. Decode and normalize according to UCT flags. Resolve the paragraph direction and obtain embedding levels from Java Bidi.
2. Keep extended grapheme clusters together. Choose the first linked font covering each cluster. Group by physical member, embedding level and Unicode script. Common and inherited characters use adjacent context where possible.
3. Reorder spans visually. Supply each span with the surrounding UTF-16 context, direction, script, matching language and feature settings. HarfBuzz selects the substitutions and positions. HarfBuzz uses the same sfnt bytes and collection index as Java's font mapping.
4. Read offsets and advances at 65,536 units per point. Invert the font Y axis for page geometry. Apply MDR orientation to the resulting outline. Angles 90 and 270 use top-to-bottom shaping with vertical metrics, including HarfBuzz defaults if a font omits vertical tables. Angle 180 rotates the horizontal result.
5. Release buffers, fonts and private native copies before returning the resolved mark. No global font registration occurs.

The 64 KiB UCT input limit still applies. A layout accepts at most 64 feature settings, 4,096 spans and 65,536 output glyphs. Fallback work and outline complexity are bounded. Native decoding also consumes memory outside the Java heap. Isolate untrusted input and keep the system library patched.

The adapter does not expose per-range features or application-specific line breaking. Script itemization is heuristic for ambiguous punctuation and mixed-script clusters. No claim is made for every OpenType feature in every font.

References include the [HarfBuzz buffer interface](https://harfbuzz.github.io/harfbuzz-hb-buffer.html), [shaping functions](https://harfbuzz.github.io/harfbuzz-hb-shape.html) and [OpenType layout common tables](https://learn.microsoft.com/en-us/typography/opentype/spec/chapter2).

## Variable instances and color layers

[Configure axes and palettes](user-guide.md#select-variable-axes-and-color-palettes) with the immutable reader. HarfBuzzLayout sets up to 64 design coordinates on each physical font before shaping. HarfBuzzPaint draws outlines from that same font through move, line, quadratic, cubic and close callbacks. This keeps interpolation and advances synchronized. A native layout owns the callbacks and releases them before releasing its fonts.

COLR v0 layer records map glyph IDs to CPAL entries in paint order. The foreground sentinel uses opaque black. The source alpha is preserved. Each color layer becomes a separate nonzero-winding path with the same placement. The interpreter accounts for every layer and advances the cursor once. For unshaped TRN and GLC, missing IDs are batched and cached per Unicode face. Explicit GIR IDs bypass GSUB.

Limits are 4,096 layers per glyph, 65,536 layers and one million outline commands per native batch, plus the document outline budget.

See the HarfBuzz [variation API](https://harfbuzz.github.io/harfbuzz-hb-ot-var.html), [drawing callbacks](https://harfbuzz.github.io/harfbuzz-hb-draw.html) and [color layer API](https://harfbuzz.github.io/harfbuzz-hb-ot-color.html).

## Advanced color glyphs

ColorGlyph resolves the selected member and glyph before rendering. The shape engine retains ownership of advances, offsets and visual ordering. HarfBuzzPaint flushes paths around raster marks in paint order. Orthogonal MDR rotation transforms the image bounds and permutes its pixels, then the page model carries further text and page transforms. Each placement consumes raster budget, including repeated cached glyphs.

- ColrPaint replays [HarfBuzz paint operations](https://harfbuzz.github.io/harfbuzz-hb-paint.html). Cairo handles clipped paths, transformed linear and radial patterns, isolated groups, Porter-Duff operations and blend modes. Sweep gradients use inverse-transformed pixel centers and premultiplied stop interpolation. Results depend on the installed HarfBuzz version, Cairo sampling and color space. Unusual stop ranges and degenerate gradients may differ from a printer.
- SvgGlyph uses [librsvg layer rendering](https://gnome.pages.gitlab.gnome.org/librsvg/Rsvg-2.0/method.Handle.render_layer.html) with the units-per-em viewport and ink bounds relative to the baseline. GlyphInput limits the document to 1 MiB after decompression, 4,096 elements and depth 64. See the [static profile](user-guide.md#advanced-color-glyphs). Palette substitution happens before XML validation. Image dimensions consume the raster budget. Logical bounds include images that librsvg omits from ink extents.
- BitmapStrikes reads [sbix](https://learn.microsoft.com/en-us/typography/opentype/spec/sbix) and [embedded bitmap tables](https://learn.microsoft.com/en-us/typography/opentype/spec/ebdt) from the selected sfnt member. It targets six pixels per point, caps duplicate chains and component recursion, and converts premultiplied [CBDT](https://learn.microsoft.com/en-us/typography/opentype/spec/cbdt) pixels to straight alpha. HarfBuzz selects compressed CBDT PNG data. The JDK must accept the font and provide the relevant ImageIO codecs.
- ColrVector mirrors clips and transforms, records SVG gradients and maps source-over and CSS blend groups. Other Porter-Duff groups use the Cairo snapshot. GlyphVectorOutput captures regenerated SVG from Cairo. Vector payloads are capped at 2 MiB and charged to the document budget. The SVG renderer embeds them as independent image documents to isolate definitions. Java2D and consumers without vector support retain the pixels.

Color payloads are limited to 4 MiB each. Each surface is limited to 4,096 pixels per side and 4,194,304 pixels total. COLR processing limits include 32 nested groups, 1,024 stops per gradient and 16,384 callback and stop operations per glyph. The document budget also covers group surfaces and sweep buffers. These checks do not replace process-level resource restrictions on native libraries.
