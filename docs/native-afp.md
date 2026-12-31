# Write and reprint AFP

[Documentation](README.md) · [Compatibility](compatibility.md) · [Field inspection](field-inspection.md) · [Sheet planning](production-sheets.md)

The development build can deliver a new AFP file for one recipient, reorder
complete groups, or compose new letters on the JVM. Keep the original in a
private directory. Every path-based example expects stable inputs, an
existing output directory and a fresh filename. These commands do not
submit a print job.

## Reprint a recipient

[Prepare the three-page sample](cookbook.md#prepare-the-sample) and stay in
the same shell. The second recipient is on page 3. Check that the new job
contains one page, its route and none of the first group's private notes.

```sh
javac -cp "$cp" -d target tools/AfpNative.java
cp="target:$cp"
java -cp "$cp" AfpNative groups "$job" "$work/second.afp" 2
java -cp "$cp" AfpNative verify-groups "$job" "$work/second.afp" 2
java -cp "$cp" examples/ScanGroups.java "$work/second.afp"
```

Expect a proof covering 9,216 pixels at 96 dpi and one group with a route.
Confirm that an outer group actually represents a recipient in your
producer's convention. AFP permits other grouping policies. A group can
contain nested groups, tags and private notes. A single page retains its
own metadata and omits the surrounding groups.

| Task | Arguments after [AfpNative](../tools/AfpNative.java) |
| --- | --- |
| Preserve all original bytes | `copy input.afp copy.afp` |
| Collect referenced resources in a standalone group | `resources input.afp group.afp library.afp` |
| Embed the required resources | `embed input.afp packed.afp library.afp` |
| Select pages in this order | `pages input.afp output.afp 3,1,2` |
| Select complete outer groups | `groups input.afp output.afp 2,1` |
| Concatenate all documents | `merge output.afp first.afp second.afp` |
| Check an existing page selection | `verify-pages input.afp output.afp 3,1,2` |

The library argument is optional for resource operations. It can also
follow the selection in `pages`, `groups`, `verify-pages` and `verify-groups`.
The reader never treats a resource name as a path or URL.

## Choose a writing policy

- **Physical copy.** `AfpWriter.copy(input, output)` checks framing and compares
  the two files byte for byte. It preserves unknown fields, flags and
  reserved bytes. The lower-level stream writer leaves the stream open and
  can leave a partial prefix on I/O failure.
- **Resources.** `AfpResources.export` and `embed` follow supported font,
  code-page, image, page segment, overlay and form references transitively.
  The default form matters even when no medium is invoked. Export requires
  a nonempty resource set. An embedded set replaces the file resource group.
- **Reprint.** `AfpReprint.open(path, library)` indexes physical ranges. Use
  `page(n)`, `group(n)` or `documents()`. Pages start at 1. Use `groups()` for
  valid outer ordinals because nested groups also occupy numbers. Each
  selected part starts a fresh document. File wrappers and their comments
  are omitted. Use `merge` for all documents or mix selections explicitly.

```java
var first = AfpReprint.open(firstPath);
var second = AfpReprint.open(secondPath, library);
var order = List.of(second.group(2), first.page(3));
AfpReprint.write(output, order, reader, 300);
var proof = AfpReprint.verify(output, order, reader, 300);
```

Reprints stage the output and check strict structure, selected field bytes,
page geometry and rendered pixels. Document Core supplies `PrintRaster` and
`SheetPlan` for the digital proof. The checks include tray, copies, side and
duplex pairing. Taking only one side of a paired sheet fails. The CLI uses
a 10 pt monospaced IBM500 fallback at 96 dpi. Use a configured
`AfpPageReader` with the producer's fonts for a representative proof.
These checks cannot establish the appearance on a physical printer.

The supported profile rejects document indexes, page references, ambiguous
or missing resources, unsupported controls and selections that lose a
required tag encoding. Identical resources can be shared. Conflicting
aliases and incompatible default forms stop the merge. Limits include 64
inputs, 100,000 pages per input and output, 32 MB and 100,000 resource
fields, a dependency depth of 64, and two billion total proof pixels at
1–1,200 dpi. Split very large jobs along recipient boundaries.

## Download in the viewer

Open a local job in the [viewer](https://carstenartur.github.io/afp/viewer.html?sample=meer),
navigate to a page and expand **Extract AFP**. Download the page or its
complete outer group. The browser validates the source and result and
copies the selected byte ranges. It accepts a narrower, self-contained
profile with local text, images, barcodes, graphics and tags. For external
resources, media controls, inherited group encodings on single pages or a
pixel and sheet proof, use the JVM.

## Edit one field or mask a proof

[Trace a visible object](field-inspection.md#trace-a-visible-object)
to locate its source. `AfpEditor.text` targets the zero-based offset of
a TRN length byte. Supply the actual encoding and both strings.
`tag` and `removeNote` target the leading 5A byte of a TLE or NOP.
Tags require the fallback encoding, name, old value and replacement.
Text and values must match the expected bytes and retain their encoded
length. Use complete controls and local fields. Wrapped, segmented or
shared edit targets are rejected. Compare the result visually because
equal byte counts do not guarantee equal glyph widths.

**Editing preserves other private data.** For a masked derivative, run
[CreateLetters.java](../examples/CreateLetters.java) and black out the
first 120 pixel rows of the second letter at 96 dpi.

```sh
java -cp "$cp" examples/CreateLetters.java "$work/letters"
java -cp "$cp" AfpNative redact "$work/letters/letter-2.afp" "$work/masked.afp" 96 1,0,0,480,120
```

Pass one or more `page,x,y,width,height` arguments, using one-based pages
and pixel coordinates from the top left. `AfpRedaction.write` requires
1–32 in-bounds boxes on **every** page, up to 1,000 pages. It replaces
pixels before encoding fresh RGB IOCA images, discards original fields,
tags, resources and print controls, then reopens and compares the masked
pixels. **Check every page before sharing.** Visible information outside
the masks survives, including names, barcodes and identifying artwork.
Regions must be chosen by the operator.

## Create a job in Java

```java
AfpComposer.create(path, "MAIL", job -> job.beginGroup("MAIL1")
        .tag("Route", "R1").page(360, 216)
        .text(24, 36, "Hannover").rule(24, 44, 312, 1)
        .endPage().endGroup());
```

Positions use points rounded to tenths. Text uses IBM500 and the default
device font, up to 253 bytes per call. Check line lengths and placement.
Document and group names take up to eight bytes, tag names and values up
to 250 bytes each. Close every group and page explicitly.

For printable sources from [Document Core](document-jobs.md), use
`AfpComposer.raster(path, name, source, dpi)`. The
[JavaPostScript example](../integration/PostScriptToAfp.java) compares two
PostScript pages with the resulting AFP at 300 dpi and reprints page 2.
Both raster creation and masking produce uncompressed RGB proof files,
rounded to the pixel grid, with at most 20 million pixels per job and
16,384 pixels per dimension. They discard searchable text and original
colour separations.
