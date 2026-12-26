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
nonnegative baseline offsets, up to four orthogonal strikes, SBCS and unscaled
aliases. FND and FNP are checked structurally only. The raster profile excludes
double-byte sections and kerning data. Tests use an
original synthetic mask. Independent font files are needed to verify actual
printer parity. The FOP fixtures have external references only.

See AFPC-0007-06, printed pages 125–164 and 168–174, for envelope, index,
pattern, orientation and positioning fields.

## Print-file resources and orientation

AfpPageReader accepts named BRS resources in a BRG before the documents.
Types 40, 41 and 42 (hex) hold a font character set, code page and coded
font respectively. Each name must match the inner envelope. The first MCF
reference resolves the inline pair before external mappings. An incomplete
inline pair fails. Caches last for one read. Encoded fields count against
the document byte limit. Raster decoding and placements consume pixels.

For Type 1 outlines the supported subset of AFPC-0007-06 (printed pages
146–168) uses one filled PFB in FNG, ASCII FNN names, 1000 relative units
and the FND nominal size. FNI supplies advances. FontBox applies the Type 1
charstrings and the reader transforms paths with the font matrix. The
per-read limit of one million path segments counts decoding and placement.
Both renderers receive the same positioned geometry. The Type 1 profile uses a single zero-degree FNO.

## Character rotation and text axes

MCF triplet X'26' specifies character rotation in the font. The raster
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
by its English full name. FQN 7E adds a direct link to the preceding base
font. Resource lookup occurs at MDR time, allowing forward references.
Each code point uses the first covering physical font, base first, in BRS
order. Duplicate base names, missing direct links and missing characters
are errors. External resource libraries, localized aliases and recursive
link traversal are outside this subset. See MO:DCA Reference 09, BRS,
pp. 160–161.

TRN supports MDR rotations 0, 90, 180 and 270 degrees. Vertical placement
uses vhea/vmtx advances, including shared advance entries. VORG supplies
the default origin and glyph overrides when present. Otherwise the top
bearing and outline bounds locate the origin. Missing vertical metrics
are rejected. Vertical GSUB substitutions are not applied.

### Unicode complex text

Standalone UCT version 1 within a single PTX consumes exactly CTLNGTH
bytes. For horizontal zero-degree Unicode fonts, NFC normalization and
Java TextLayout provide bidirectional layout and shaping. Supported
BIDICT values are 02, 04, 05 and 12 with GLYPHCT 01 (hex). Disabling
both controls with 20 uses TRN. The reader supports paragraph reset,
cursor preservation and alternate RTL positions. Other modes, GLC
chains and shaping across control sequences are unsupported. See PTOCA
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
