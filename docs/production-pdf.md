# Print exchange on the JVM

[Documentation](README.md) · [PDF and PDF/A](pdf.md) · [Local example](../tools/AfpPress.java)

The experimental PDF/X-4 writer targets a single, named CMYK printing
condition. Ask the printer for its ICC output profile and required page boxes.
Use trusted profiles and fonts with embedding rights. No print profile or
font is bundled. Start with the [independent file and plate checks](#check-the-finished-file).
Run a production preflight and compare a representative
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
must be new.

**Choose the actual source printing condition.** Omitting the optional
final argument asserts that device CMYK is already separated for the
supplied press profile. If you have an explicit input ICC file, append
its path to the command. The CLI requires byte-identical profiles before
writing anything. A difference, even in metadata, stops the job. Review the
condition with the printer. Re-separating for another press can change every
plate and requires a separate color conversion workflow.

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

## Which separations survive

| Source | PDF/X-4 and PDF/VT-1 processing |
| --- | --- |
| IOCA four-band CMYK JPEG tiles | The reader saves the four 8-bit planes after JPEG decoding. The writer emits their original samples in C, M, Y, K order in a lossless Flate stream with DeviceCMYK. This includes split bands, empty planes and reordered directory entries. |
| GOCA process colors and PTOCA extended text colors | Solid fills, strokes, markers, text, rules, glyph foregrounds and supported bilevel masks carry the source ink quartet. Alpha coverage remains separate. Two marks can look black on screen and use different plates. |
| CMYK gradient stops | The writer interpolates all four components in DeviceCMYK. Mixed RGB and CMYK stops fail. |
| sRGB marks, ordinary JPEGs and RGB gradients | The JDK converts RGB pixels and solid colors through the output profile. RGB gradients interpolate in a generated ICC v4.2 sRGB matrix space. Their conversion is left to the receiving raster image processor (RIP). |
| Display and archival output | The browser, SVG, raster, ordinary PDF and PDF/A paths continue to use the display colors. |

The guarantee begins at the **decoded** image samples or explicit process
operands of supported marks. Original JPEG compression, colors lost before
reading the AFP, embedded color management resources, spot inks, overprint,
screening and a total ink limit are outside this guarantee. Pure K stays pure K
when specified as CMYK. A black RGB value has no original K channel.
Unsupported paint servers such as tiled path patterns fail export. The
writer declares untrapped content. Inspect ink coverage and type on a proof.

The press target requires a trusted four-channel printer profile (ICC v2 up
to 2.4 or v4 up to 4.2). It checks the header, directory and required tags
including the gamut and forward and reverse rendering-intent tables. These
checks do not qualify a physical press. Profiles that work for preview can
fail this test. The browser comparison fixtures `default_cmyk.icc` and
`ps_cmyk.icc` lack required output tags and remain useful for preview only.
For an explicit JVM source profile, `withCmykProfile` keeps the preview and
source samples. A mismatched output profile fails when the image is replayed.
Always discard partial streams. Unprofiled device tiles store four bytes per
pixel and generate the preview lazily. An explicit ICC preview adds another
four bytes per pixel. Repositioning shares the immutable sample storage.

Unresolved logical text requires one approved static TrueType fallback with
suitable glyphs and embedding rights. Outlines and bitmap strikes remain
graphical marks. The caller must ensure the fallback matches the job.

## Check the finished file

Use both [pdf0](../tools/press-check/pdf0/README.md) and the separate
[pypdf preflight](../tools/press-check/README.md). Both read the serialized
file independently of the writer. Each reports a **subset** of ISO 15930-7:2010
and ISO 16612-2:2010. The checks complement each other. For example, the
pypdf test caught a missing page-to-recipient link that pdf0 v0.9.1 accepted.
The optional Info dictionary also mirrors the XMP trapping state for readers
that require that entry.

```sh
target/afp-pdf0 x4 press.pdf
python3 tools/press-check/preflight.py press.pdf
target/afp-pdf0 vt1 run.pdf
python3 tools/press-check/preflight.py --require-vt run.pdf
```

See the [plate regression and measured results](../tools/press-check/plates.md)
for independent rasterization and sample comparisons. Configure the RIP to
honor the embedded output intent. Assigning a different default CMYK source
can cause an unwanted second separation. Obtain the print provider's preflight
and proof before using the output for production.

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
