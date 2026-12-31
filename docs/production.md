# Check and convert an AFP print job

[Documentation](README.md) · [Viewer comparison](compare-viewer.md) · [Java example](../tools/AfpProduction.java) · [Java recipes](cookbook.md) · [Target comparison](compatibility.md#output-targets)

Start with a known job, a trusted reference and the producer's resource
mappings. The examples below use JDK 25, IBM500, a ten-point monospaced
fallback and local files. Keep the inputs stable and the output directory
private. Use [the Java API](user-guide.md#supply-an-afp-resource-library)
when the job requires a different code page, metrics or a resource library.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
javac -cp "$cp" -d target tools/AfpProduction.java tools/AfpPress.java
cp="target:$cp"
```

**First run with a recipient job.** Confirm the group boundaries with the
[range check](cookbook.md#check-recipient-ranges). [Rehearse the export](#rehearse-pdf-output)
and resolve any findings before [splitting the job](#separate-recipients).
For variable print exchange in one file, use [PDF/VT-1](production-pdf.md#export-pdfvt-1).

To try the first two steps without customer data, use the [synthetic job](cookbook.md#prepare-the-sample).
Keep the classpath from the commands above. Set `TTF` to the path of a
trusted, embeddable static TrueType font. The CLI requires a fallback file
even though this sample contains image pages only.

```sh
work=$(mktemp -d)
job="$work/data/job.afp"
java -cp "$cp" examples/MakeCookbookJob.java "$work/data"
java -cp "$cp" examples/ScanGroups.java "$job"
java -cp "$cp" AfpProduction check "$job" "$TTF"
```

Expect two groups covering pages 1–2 and 3. Check that the JSON reports
`"ready":true`, three pages, 51 physical fields and no issues. Keep the
same shell for the [private metadata example](#separate-recipients).

## Compare a migration

For reordered pages or a conversion between AFP, PPML and PDF, use the
[cross-format page comparison](ppml.md#align-pages-across-formats).
For two AFP jobs in the same page order, run the following check.

```sh
java -cp "$cp" AfpProduction compare approved.afp candidate.afp 2
```

A strict comparison exits with status 1 on any difference. It checks matching
page numbers at 96 dpi and reports missing trailing pages through the two
counts. Changed page sizes, mapped text structure, pixel counts and the
bounding rectangle of visible changes are separate findings. Up to 200
changed page pairs are listed. The optional tolerance is an absolute
difference per RGB channel, from 0 to 255. It affects pixel counts only.

The JVM also fingerprints the full physical stream and selected field
categories in order, including reserved bytes. A NOP-only change can
therefore fail a strict comparison. Use the report's individual fields to
implement a migration policy. Inspect raw differences in the
[viewer](compare-viewer.md). The two passes assume stable local files.
Insertion shifts subsequent pairs. Equal renderings can share a decoding
error. Barcode fields are compared as bytes, not decoded business values.

For other Document Core inputs call
[PageComparison.compare](https://github.com/carstenartur/document-core/blob/main/document-desktop/src/main/java/io/github/carstenartur/document/desktop/PageComparison.java)
with two repeatable pages. Options accept up to 32 pixel masks and an
explicit resolution. The result uses top-left coordinates. A size change
skips pixel comparison. Both the comparator and the printer adapters use
bounded strips, the JVM JPEG decoder and Java desktop font resolution.
Install the expected fonts on both systems. Desktop logical font selection
can change outlines and metrics.

## Rehearse PDF output

```sh
java -cp "$cp" AfpProduction check job.afp fallback.ttf > report.json
```

Choose a trusted, embeddable TrueType font. [Preflight](../src/main/java/io/github/carstenartur/afp/AfpPreflight.java)
runs the [producer checks](validator.md) and independently exercises the
configured encoder through its final write to a discard stream. A producer
finding does not stop that trial. The CLI returns success only when the
structure passes and at least one page was successfully exported.

The JSON includes the producer report, the count of accepted pages, and
the first output blocker with a suggested action. Its zero-based byte
offset identifies the last observed physical field. A page replay failure
points to that page's EPG. Setup and finalization can have no page.
Exception text, recipient names and field payloads stay out of the report.
Only supply a local encoder to the rehearsal API. Never attach a network
printer or an encoder with other external effects. This trial cannot
certify PDF standards, actual stock or physical print quality.

## Separate recipients

```sh
java -cp "$cp" AfpProduction split grouped.afp new-folder fallback.ttf
java -cp "$cp" AfpProduction split-a grouped.afp archive-folder fallback.ttf TLE:Order
```

Use these commands only if the producer defines each **outermost named
group** as one recipient. Nested groups stay with that recipient. Empty
outer groups, ungrouped pages, inconsistent nesting, scanner diagnostics
and changed input stop export. The limit is 100,000 logical pages. The
[JVM writer](pdf.md) keeps the common job resources available for each
new PDF. The second example requests experimental PDF/A-2b with the JDK
sRGB profile. Validate archives separately.

Each successful run creates a new directory. Check the SHA-256 digest
and inclusive, one-based page range for each numbered PDF against
`index.csv` or `index.json`. Both indexes carry document and group
ordinals. File names never contain customer values. Only the JSON index
can receive selected values from the immediate outer group. For example,
to include a contract number from the [sample group profile](nop-profiles.md#select-a-profile),
save that UTF-8 Java properties file as `archive.properties` in the working
directory. Continue with the synthetic job from the start of this guide.

```sh
java -cp "$cp" AfpProduction split "$job" "$work/contracts" "$TTF" \
    --nop-profile archive.properties NOP:contract
cat "$work/contracts/index.json"
```

Only the first group's `attributes` should contain `"NOP:contract":"000000000001"`.
The second group's object is empty. Missing keys are omitted.
Duplicate selected values fail the job. Raw NOPs and page-local attributes
are excluded. No index fields are added to the PDF metadata. The pages
still contain all their visible data.

Use a new private destination on the same filesystem as its parent.
The staged directory is moved into place only after all pages, both indexes
and the source digest have been checked. A process crash can leave a
private staging directory. Secure and remove any abandoned output.

## Check sheets and produce PCL

```sh
java -cp "$cp" AfpProduction sheets job.afp > sheets.csv
java -cp "$cp" AfpProduction pcl job.afp output.pcl 600 7=4
```

Review the [physical sheet plan](production-sheets.md) first. Here selector
7 means printer source 4 by explicit agreement with the device owner.
Omit the mapping if the job uses the device default. Unknown tray mappings
stop conversion. Confirm duplex capability, binding, margins and stock on
that printer. A zero back on a duplex sheet produces an extra form feed.

[Pcl5e](https://github.com/carstenartur/document-core/blob/main/document-pcl/src/main/java/io/github/carstenartur/document/pcl5e/Pcl5e.java)
outputs portrait A4, Letter or Legal at actual size, at 300 or 600 dpi.
The encoder thresholds sRGB luminance to one bit, with no dithering. It
rejects black pixels outside the supported logical or printable area.
It packs each row with mode 2 compression. The target takes a one-up
sheet plan and checks page count and matched front/back geometry. The
[AFP adapter](../src/main/java/io/github/carstenartur/afp/AfpPcl.java)
verifies both passes against the same source digest. It handles the
supported internal MCC and MMC controls separately from the page marks.
It writes a file only. No queue is selected or contacted.

See the [HP PCL 5 Technical Reference](https://www.hp.com/ctg/Manual/bpl13210.pdf),
table 2-1 and chapters 4, 5 and 15. Verify resolution, tray choices and
blank backs on the actual device before printing a batch. This profile
does not generate PCL XL, native text, color raster or finishing commands.

## Other output targets

- [PWG Raster and IPP](production-ipp.md) for a configured network printer.
- [PDF/X-4 and PDF/VT-1](production-pdf.md) for experimental print exchange
  with a supplied CMYK output profile. [Verify the original separations](../tools/press-check/plates.md)
  and run a production preflight before printing.
