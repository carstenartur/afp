# Inspect the delivered press PDF

This optional, offline checker opens a finished PDF with pypdf. It has no import
from the PDF writer and receives no job model, fonts, profiles or expected page
counts from the exporter. It inspects the data actually embedded in the PDF.
See also the [separate pdf0 check](pdf0/README.md) and the
[CMYK plate regression](plates.md).

**A successful run covers the subset below. It cannot certify PDF/X-4 or
PDF/VT-1 conformance.** Before production use an independent preflight
product with the intended ISO profile and obtain a proof from the print shop.

## Run locally

Tested on Python 3.12.16 with pypdf 6.21.4 (BSD-3-Clause). The optional test
dependency is outside the Java and viewer distributions. In an isolated
environment install `pypdf==6.21.4`, then run from the repository root.

```sh
python3 tools/press-check/preflight.py proof.pdf
python3 tools/press-check/preflight.py --require-vt recipients.pdf
python3 tools/press-check/mutations.py proof.pdf recipients.pdf
```

The checker writes one JSON record per input, in order. Exit status 1 means at
least one file needs review. `subset-passed` means every implemented check
completed without a finding. `review` includes rule violations, parse failures
and features outside this profile. Use `--require-vt` when a document must
retain its recipient structure. Otherwise a file stripped of both VT
identification and the hierarchy could pass as plain PDF/X-4.

Run on trusted local exports or inside a separate resource-limited process.
Parsing, decompression and the mutation copies can consume substantial memory.
The JSON uses page and object numbers without copying text or private tag
values. Parser warnings on standard error can contain data from a malformed
file. Keep the input, errors and logs private.

## What is checked

Rule names starting with `X` refer to [ISO 15930-7:2010](https://www.iso.org/standard/55843.html),
the PDF/X-4 complete exchange profile. Those starting with `VT` refer to
[ISO 16612-2:2010](https://www.iso.org/standard/46428.html), the PDF/VT-1
single-file profile. The suffix after the clause is a local diagnostic name.
`scope`, `parse` and `pdf` findings identify implementation limits, malformed
input or underlying PDF issues.

| Clauses | Checks |
| --- | --- |
| X 6.1–6.3, 6.7, 6.8, 6.14, 6.15 | Resource resolution for the checked operators, external streams, references, PostScript XObjects, stream filter names, encryption and permission keys |
| X 6.4.2, 6.4.3 | Single PDF/X intent, printing-condition identification, embedded printer-class ICC header, channels, directory bounds, required transform tags and selected LUT shapes, device color use in paths, text, page groups, images and shadings, RGB source matrix and tone curve headers |
| PDF 1.6 §§3.9, 4.5, 4.6, 7.5 | Component count and range for CMYK paint, axial and radial coordinates, interpolated and stitched gradient function sizes, 8-bit DeviceGray soft masks and matte dimensions |
| X 6.5.1–6.5.3 | Embedded Identity-H CIDFontType2 programs, TrueType table bounds, used CID to glyph mappings, missing glyphs, horizontal advances within rounding to a thousandth of an em |
| X 6.9–6.11 | XML syntax, unfiltered XMP, selected schema prefixes and properties, cross-checks against Info, trapping, dates, title, identifiers and PDF/X-4 marker |
| X 6.12, 6.17 | Positive page boxes, containment, exactly one finished area, annotation placement |
| X 6.13, 6.16, 6.18–6.23, 6.26 | Selected graphics state, halftone and blend restrictions, image geometry, decoded length for Flate images, alternate print image flags, actions, unknown operators, page preferences, presentation controls, rendering intents, XFA |
| VT 6.2.1, 6.3 | PDF/X-4 checks plus PDF/VT-1 identification and matching modification timestamps |
| VT 6.5, Tables 3 and 4 | Root, levels, recipient level when present, parent and page references, chunked child arrays, duplicate or cyclic parts, exact depth-first coverage, page order, single-page and multi-page range rules |
| VT 6.6 | Dictionary type when document part metadata is present |

For painting and soft masks see the
[PDF Reference, version 1.6](https://printtechnologies.org/standards/files/pdf-reference-1.6-1.pdf),
especially Tables 7.11 and 7.12. The gate flags paint operands outside
the unit interval, even if a renderer can clamp them. For the source and
output profile tags see [ICC.1:1998-09, Tables 27 and 29](https://archive.color.org/files/ICC-1_1998-09.PDF)
and [ICC.1:2004-10, 8.2, 8.4 and 8.5](https://archive.color.org/files/ICC1v42_2006-05.pdf).
In particular, a four-channel output profile can render in a color management
system yet lack the required gamut or rendering-intent tables. Display
conversion alone cannot establish suitability for press exchange.

## Regression controls

Use a CMYK X-4 control with an image on page one and a CMYK VT-1 control
with at least one recipient and embedded live Type0 text. The mutation
script targets the project's direct page content streams, XMP attribute
syntax and CID width arrays. It serializes a fresh copy for each change,
checks the unmodified reserialization first and requires each negative case
to produce its expected diagnostic. These generated variants stay in memory.

Two local pairs of image and recipient jobs with a complete CMYK profile
passed these checks. Each pair exposed all 54 mutations, including a missing
gamut table, a changed CID advance, an out-of-range CMYK stroke and a broken
document-part parent. Earlier exports using two other CMYK profiles triggered
missing-tag diagnostics even though the 1,000-page sample had ten correctly
linked recipient records.

A separate vector pair exposed all 74 mutations. Both files used a masked
CMYK image, an ICCBased RGB gradient with a version 4.2 matrix profile,
a stitched CMYK gradient, text and a Form XObject. The script also checked
a valid radial variant and a negative-radius variant. The mutation count
depends on the resources present in the two input files. No sample files,
third-party profiles or fonts are distributed here.

## Limits

The checker targets the project's PDF 1.6, UTF-8 XMP, direct device-color,
raw or Flate image, grayscale soft mask and horizontal TrueType output.
Its gradient checks cover DeviceCMYK and matrix-based ICC RGB, interpolation
and stitching. They do not prove the shape, gamut or numerical accuracy of
the profile or rendered gradient. A legitimate file from a
different workflow may need review. The checker records at most 50 findings
and a failed prerequisite can suppress later checks. It does not implement
all PDF grammar, encoding, architectural or cross-reference limits, general
RDF or ICC validation, arbitrary color spaces, gamut accuracy, overprint,
all transparency and optional content cases, all image codecs, alternate
appearance equivalence, glyph shapes, full font tables, embedding licenses,
actual trapping or print fidelity. It does not establish historical ID
uniqueness, validate arbitrary DPM schemas, prove recipient identity or check
every XObject reuse rule in VT 6.7. Multiple-file exchange and streaming VT
are outside scope.
