# Print exchange on the JVM

[Documentation](README.md) · [PDF and PDF/A](pdf.md) · [Local example](../tools/AfpPress.java)

The experimental PDF/X-4 writer targets a single, named CMYK printing
condition. Ask the printer for its ICC output profile and required page boxes.
Use trusted profiles and fonts with embedding rights. No print profile or
font is bundled. Run an independent PDF/X preflight and compare a representative
proof against the original before sending a job to production. Passing the
[PDF/A checks](pdf.md) establishes no PDF/X conformance.

## Export PDF/X-4

Use JDK 25 from the AFP checkout. The sample assumes IBM500 and a
monospaced fallback. For other fonts, external resources or source encodings,
configure the reader in your application as described in the [user guide](user-guide.md).

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
java -cp "$cp" tools/AfpPress.java x4 job.afp press.pdf fallback.ttf press.icc \
    "December run" "Press 7 coated stock" 9 3
```

The example keeps the full media. It places each trim edge nine points
inside the media and extends bleed three points outside trim. Supply
`0 0` for explicitly untrimmed stock. Both values apply to every edge in
points. The writer never invents bleed artwork. A negative margin, bleed
outside the media or a trim size below one point fails. The destination
must be new. An optional final argument specifies the **source** CMYK ICC
file for supported AFP image tiles.

For either AFP or JavaPostScript pages, use the same Document Core target.

```java
var press = new io.github.carstenartur.document.desktop.CmykPress(outputIcc);
var settings = new io.github.carstenartur.document.pdf.PressPdf.Settings(
        "December run", "Press 7 coated stock", 9, 3);
var pdf = press.x4(output, fallbackTtf, settings, 512L << 20);
DocumentJob.run(source, pdf, DocumentJob.Limits.DEFAULT);
```

Discard partial output after failure. The writer borrows the stream.
One transform serves one thread. Use the actual printing condition as the
identifier. The writer makes no registry claim.

## Color and scope

- The target embeds the supplied CMYK printer profile (ICC v2 up to 2.4 or v4 up to 4.2) in a PDF 1.6
  output intent. The JDK transforms sRGB vector marks, text, decoded JPEGs and
  image pixels to process CMYK. CMYK image data is compressed in batches of
  up to 16,384 pixels. A JPEG decoder additionally holds its decoded image.
- Gradients use embedded ICC-based sRGB so that interpolation happens before
  color conversion by the receiving RIP. Pages blend in CMYK. Alpha masks
  keep their coverage. The usual PDF font and replay restrictions apply.
- Document Core receives sRGB display marks. Original CMYK separations,
  black-only text and a specific total ink limit are not guaranteed. Source
  AFP conversions, including approximations, still apply. This route cannot
  preserve spot inks, overprint instructions or screening. The output declares
  untrapped content. Inspect plates and type on a proof.
- The writer embeds one approved static TrueType fallback for unresolved
  logical text, subject to font and glyph checks. Outlines and bitmap strikes
  remain graphical marks. The caller must ensure the fallback matches the job.
- The metadata, output intent and page boxes follow ISO 15930-7:2010,
  clauses 6.4, 6.9–6.12. See the [PDF Association overview](https://pdfa.org/technical-side-and-requirements-of-pdfx/).
  The tests exercise serialization, color conversion, channel order, metadata
  and geometry with a synthetic ICC test transform. They do not certify every
  combination of inputs or characterize a physical press.

## Export PDF/VT-1

For a single-file variable print job, use `vt1` with the same press settings.

```sh
java -cp "$cp" tools/AfpPress.java vt1 grouped.afp run.pdf fallback.ttf press.icc \
    "December run" "Press 7 coated stock" 9 3
```

Choose this route **only when each outermost named page group represents
exactly one recipient**. The writer indexes the file first, verifies the
input digest during rendering and requires one complete partition of output
pages in the original order. Ungrouped pages, empty recipients, ambiguous
structure and page count mismatches stop export. Verify that group boundaries
are correct for the particular producer. This tool does not impose sheets,
add blank backs or assign printer trays.

| AFP structure | PDF/VT-1 structure |
| --- | --- |
| Print job | Root document part at level 0 |
| BDT document | Document part at level 1 |
| Outermost BNG group | Recipient leaf at record level 2 |
| BPG page | Reference back to its leaf, included in that leaf's page range |
| Nested group | Its pages remain in the outer recipient |

Group names, TLEs and private NOP payloads are **omitted from metadata by
default**. The CLI writes structural references only. Printed page content
remains visible to anyone with the file. Restrict access to the entire job.

The [AFP adapter](../src/main/java/io/github/carstenartur/afp/AfpPrintRecords.java)
can attach selected group values to a recipient's document part metadata
(DPM). Supply an explicit `AfpGroups.Selection` with approved `TLE:name` or
`NOP:name` keys and fresh NOP decoders, then pass a mapping from those keys to
the receiving system's registered PDF names. Every mapped value must occur
exactly once per group. No raw fields are copied. The writer accepts a
four-character alphanumeric prefix starting with a letter, an underscore and
a short ASCII name starting with a letter. The application is responsible
for confirming registration, meaning and authorization. Mapped values are
printable text of at most 1,024 UTF-16 units. Their contents are visible
in the PDF. For example, with `orderKey` agreed with the print provider,

```java
var selection = new AfpGroups.Selection(Charset.forName("IBM500"),
        Set.of("TLE:Order"), List.of());
AfpPrintRecords.write(sourcePath, reader, resources, selection,
        Map.of("TLE:Order", orderKey), press, settings, output, font, 512L << 20);
```

For a different Document Core input source use
`press.vt1(output, font, settings, limit, records)` and `DocumentJob.run`.
Each `PdfRecord` specifies its document number, first and last **absolute**
one-based output page, and approved DPM text fields. The writer bounds jobs
to 100,000 pages and 100,000 recipients, subject to the 500,000-object PDF
budget, configured byte limit and separate metadata limits.

The writer implements the single-file structure of ISO 16612-2:2010,
clauses 6.2–6.6. It emits PDF/X-4 and PDF/VT-1 identifiers, synchronized
metadata dates, a document part tree and page references. The tests verify
both directions of those references. See [PDF/VT at the PDF Association](https://pdfa.org/resource/iso-16612-pdfvt/).
Check PDF/VT conformance independently and confirm recipient interpretation
with the intended production system.
