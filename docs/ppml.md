# PPML print jobs

[Documentation](README.md) · [Compatibility](compatibility.md) · [Shared Document Core](document-jobs.md) · [Viewer](https://carstenartur.github.io/afp/viewer.html)

**Development checkout.** The third alpha predates the PPML module and
browser controls. Build from the same commit when comparing output.

A personalized print job can store a logo once and place it at different
positions for many recipients. The PPML reader resolves those placements
in document order. It treats each `DOCUMENT` as a separate unit. Confirm
that your producer uses one such unit per intended recipient before
splitting or exchanging production data.

## Open a local job

Try the [interactive sample](https://carstenartur.github.io/afp/?sample=muster)
or download the [complete ZIP](https://carstenartur.github.io/afp/samples/muster.zip).
It has two recipients and three pages. One frame appears on every page.
The body changes each time. In the gallery, select **Dokument → 2** to
jump to the orange page. To check the six placements independently,
[inspect the sample on the JVM](developer-guide.md#verify-the-ppml-module).

In the [viewer](https://carstenartur.github.io/afp/viewer.html), expand
**Open PPML**. Select a manifest and its sibling images together or open
a ZIP containing one top-level `.ppml` file. Use ZIP for nested paths.
Select **Jump to document** to move to a recipient's first page. Every
file stays local. For a test file, [create a sample package](#convert-a-job).

The [typed browser example](../tools/teavm/npm/README.md#ppml-image-preview-in-a-development-checkout)
uses `openPpml` with local blobs, one-based page numbers and an explicit
`close()`. XML parsing runs on the main thread. The browser previews JPEG
and PNG artwork. Unsupported media produce a page error. Use the JVM for
conversion or output.

## Read the XML on the JVM

Run these commands from the repository root with JDK 25 and Maven. The
reactor builds AFP and the optional PPML module together. The modules
use the same [Document Core libraries](document-core.md). PPML adds
PDFBox for embedded PDF preview.

```sh
mvn -B -f ppml/reactor.xml -pl :ppml -am verify \
  org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="ppml/target/classes:$(cat ppml/target/classpath.txt)"
```

Pass a stream and, for loose files, an explicit map from relative names to
bytes. The reader copies the attachments. It never uses the working
directory, extracts files to disk or follows a network reference.

```java
var job = PpmlJob.read(input, Map.of("images/logo.jpg", logoBytes));
for (var page : job.pages()) {
    System.out.println(page.document() + " " + page.width() + " " + page.height());
}
DocumentJob.run(job.source(), new PdfDocument(output, fontBytes), DocumentJob.Limits.DEFAULT);
```

`PpmlJob` is in `io.github.carstenartur.ppml`. The output types are
`io.github.carstenartur.document.DocumentJob` and
`io.github.carstenartur.document.pdf.PdfDocument`. The caller closes
the streams and discards any partial output on failure. Labels can contain
personal information. Avoid logging them.

## Select embedded decoders

Use `job.source(renderer, decoders)` to control processing of embedded
print data. These adapter types are in `io.github.carstenartur.ppml`.
For bitmap artwork alone, disable the print decoders and leave
the separate PostScript adapter unset.

```java
var renderer = new PpmlRenderer(144, null);
var bitmaps = job.source(renderer, PpmlDecoders.NONE);
```

To allow AFP while disabling PDF and PostScript, supply only the
AFP adapter and cap decoded input per emission.

```java
var afp = PpmlDecoders.standard().afp();
var selected = new PpmlDecoders(afp, null, 64L << 20);
var source = job.source(new PpmlRenderer(144, null), selected);
```

Each emission uses its own cache and byte budget. The default budget
is 512 MiB. It charges the input bytes for actual decodes across pages
and replays, including bitmaps and enabled PostScript objects. Cache
hits incur no second charge. This limit is separate from the ZIP input
limit and the size of the decoded pixel surface.

`PpmlDecoders.standard()` supplies the usual AFP and PDF adapters.
Use it for the same decoder choices as `job.source()`. A null adapter
declines that format. Host decoders must bound parser work and resource
use and reject external URLs. PostScript remains a [separate opt-in](#use-javapostscript).

## Supported print profile

The [PPML 3.0 functional specification](https://ppml.pages.dev/specs/PPML_v30_20100511.pdf)
and [packaging specification](https://ppml.pages.dev/specs/PPML_v30_PKGING_20100510.pdf)
describe a wider format than this implementation. The reader stops at
the first error. A location such as `§7.14 at 4:66 <SOURCE>` identifies
the clause and the XML parser's line and column after the start tag.
Check the encoded asset separately. Successful parsing alone does not
establish that every asset decodes or that a printer accepts the job.

| Instruction | Supported behavior |
| --- | --- |
| §§7.3–7.7 | UTF-8, version 3.0, namespace `urn://www.podi.org/ppml/ppml3`, JOB or DOCUMENT_SET, DOCUMENT, PAGE and inherited PAGE_DESIGN with TrimBox. The preview crops to trim. |
| §7.8 | Leading CONFORMANCE declarations are producer claims. They do not enable extra instructions or certify a subset. |
| §§6.1–6.4 and 7.9–7.14 | Lower-left origin, points, ordered marks and objects, translations, VIEW matrix, rectangular clipping and positive source dimensions. |
| §§7.14.4 and 7.16–7.20 | Local external data, plain UTF-8 and Base64 internal data, named internal data and concatenated parts. A SOURCE needs a data child. An empty value paints nothing. |
| §§6.5 and 7.21–7.24 | Previously defined occurrences in enclosing scopes, including translated reuse. Each input has isolated definitions. |
| Outside the profile | Legacy namespaces, DTDs, imposition, global caches, printer font sets, soft masks, non-default blending, multiple copies and PPML/VDX. Unsupported instructions fail explicitly. |

The JVM accepts up to 8 MiB of XML, 100,000 elements, 32 levels,
2,048 package entries, 32 MiB per file and 64 MiB total expanded input.
A ZIP archive must fit in 64 MiB. Keep resource paths relative and
case-exact. A file name component can use up to 31 printable ASCII
characters, a path up to 127. Decoded image surfaces are limited to
16 million pixels. [Isolate untrusted input](../SECURITY.md#processing-untrusted-files).
Limits on pages and pixel visits do not measure memory used by codecs.

The JVM also accepts single-image TIFF, a single unencrypted PDF page
with matching media and crop boxes and no rotation, and one AFP page
(`application/vnd.ibm.modcap`). PDF artwork uses PDFBox at 144 dpi by
default. Declare sizes in points. PDF, AFP and PostScript pages must
match the declared dimensions. Decoded images use RGB for display.

## Use JavaPostScript

PostScript execution requires explicit application approval. The optional
[adapter and executable example](../ppml/examples/PpmlPostScript.java)
runs a fresh interpreter per replay. Use JavaPostScript classes built
[against one shared core](document-core.md#building-the-consumers).
Keep untrusted programs in a restricted process with time and memory limits.

```sh
cp="$cp:../JavaPostScript/target/classes"
javac -cp "$cp" -d ppml/target/examples ppml/examples/PpmlPostScript.java
java -cp "$cp:ppml/target/examples" PpmlPostScript
```

The example checks every pixel with and without a final `showpage` and
rejects multiple pages in a single object. Pass the adapter to
`job.source(new PpmlRenderer(144, new PpmlPostScript()))` to opt in.

## Write a reusable object

The writer takes encoded bytes. Verify the image format and your right
to embed it before calling `object`. This example places one logo on two
US Letter pages for separate recipients.

```java
var writer = new PpmlWriter();
int logo = writer.object("image/png", logoBytes, 120, 48);
writer.page(612, 792, true, List.of(new PpmlWriter.Mark(logo, 36, 708)));
writer.page(612, 792, true, List.of(new PpmlWriter.Mark(logo, 456, 708)));
writer.write(output);
```

Coordinates measure points from the lower left. Use `false` for another
page of the same document. Matching bytes, media type and dimensions share
one definition. Each registered object must appear on a page. The writer
leaves the stream open. The ZIP contains `job.ppml` and the referenced
files under `images/`.

## Convert a job

After the [Maven build](#read-the-xml-on-the-jvm), run these commands
in the same shell. Use fresh output names. The sample contains two outer
page groups covering pages 1–2 and 3. All three pages look alike.

```sh
tool=io.github.carstenartur.ppml.PpmlTool
java -cp "$cp" examples/MakeCookbookJob.java target/ppml-input
java -cp "$cp" "$tool" from-groups target/ppml-input/job.afp target/proof.zip 144
java -cp "$cp" "$tool" inspect target/proof.zip
java -cp "$cp" "$tool" pdf target/proof.zip target/proof.pdf
java -cp "$cp" "$tool" compare target/ppml-input/job.afp target/proof.zip 144
```

Expect two documents, three pages, one source and three references.
`inspect` resolves the manifest without decoding every image. For PDF/A
and press output, supply your own profiles. Replace the quoted condition
with the intended print condition.

```sh
java -cp "$cp" "$tool" pdfa target/proof.zip target/archive.pdf sRGB.icc
java -cp "$cp" "$tool" vt target/proof.zip target/run.pdf print.icc "Print condition"
java -cp "$cp" "$tool" from-vt target/run.pdf target/roundtrip.zip 144
```

| Route | What to check |
| --- | --- |
| AFP to PPML | `from-afp` makes one document. `from-groups` needs complete outer named page groups and snapshots up to 64 MiB in a temporary file. The CLI uses an IBM500 monospaced fallback. For custom resources, pass a configured source to `PpmlConversions.proof`. |
| Document Core to PPML | Pass a source, output stream, dpi and inclusive last page numbers such as `List.of(2, 3)`. The writer encodes nonwhite RGB bands up to 256 rows high. Identical bands can share storage. |
| PPML to PDF | `pdf` renders a normal PDF. `pdfa` targets PDF/A-2b with an sRGB profile. Run [independent validation](pdf.md) before archiving. The CLI never enables PostScript. |
| PPML to PDF/VT-1 | `vt` maps each nonempty document to one recipient in a single job. Check [press settings and separations](production-pdf.md) before printing. |
| PDF/VT-1 to PPML | `from-vt` accepts the Document Core DPart layout with PDF/VT-1 identification and a complete recipient partition. Each page becomes a PNG. Limits include 64 MiB input, 16 million pixels per page and 128 million per job. |

**Keep the originals.** The proof routes into PPML retain visible page
content at the chosen resolution. They lose searchable text, private
metadata, vector objects and original CMYK separations. Artwork itself
can contain personal data. A later CMYK conversion cannot recover the
plates. There is no general PPML-to-AFP writer.

## Align pages across formats

`compare` accepts `.afp`, `.ppml`, `.xml`, `.zip` and `.pdf`. It reads each
source once, fingerprints page dimensions and RGB pixels over white at
the requested dpi, and keeps up to one billion pixel visits per input.
Use the same fonts, profiles and resolution on both sides. For a custom
source, call `JobComparison.compare(left, right, dpi)`.

```sh
java -cp "$cp" "$tool" compare target/ppml-input/darker.afp target/proof.zip 144
```

The CSV columns are `left,right,kind,ambiguous`. Page numbers start at
one. Zero marks an absent page. Ordered exact matches are `SAME` even
when earlier insertions change page numbers. Out-of-order matches are
`MOVED`. Within gaps, the tool pairs remaining pages by position as
`CHANGED` and reports the rest as `INSERTED` or `REMOVED`. These provisional
pairs and repeated page images are ambiguous. Verify the recipient
boundaries separately. A visual match cannot prove that two addresses
or metadata records belong together.

This example flags only page 3 as changed and exits with status 1.
Status 0 means visual equality in order. Status 2 indicates a command
or processing error. Use the [AFP migration checks](production.md#compare-a-migration)
for stream digests and the [viewer](compare-viewer.md) for a pixel overlay.

## Reproduce the checks

Run `python3 ppml/check_interop.py` with Pillow and Poppler's
`pdftocairo` after the Maven build. The offline test constructs its own
ZIP and page coordinates in Python, renders the Java PDF at 72 dpi and
compares both pages with independently placed artwork. It then inspects
the Java writer's ZIP, XML, references and PNG with Python and checks all
three comparison exit codes.

| Local check | Observed result |
| --- | --- |
| Generated PNG and optional [CC0 JPEG](https://github.com/domdomegg/sample-files/blob/d2baa46a5927e00df94f95c6785cefd37d44b360/sample.jpg) | For each asset, all 207,360 pixels across two pages matched with `pdftocairo`. Chromium also matched the JPEG reference. Pass the pinned JPEG path as the script's only argument for that extra PDF check. |
| Same JPEG PDF with `pdftoppm` at 72 dpi | 39,080 pixels differed per page. Maximum absolute differences were 8 red, 32 green and 16 blue. Decoded embedded RGB samples were unchanged. Record the rasterizer when comparing results. |
| JavaPostScript placement | Both variants matched all 5,120 pixels each. The two-page input was rejected. |
| Sample archive and print files | veraPDF passed PDF/A-2b. The [local preflight](../tools/press-check/README.md) and [independent PDF checks](../tools/press-check/pdf0/README.md) reported no findings for the sample PDF/VT-1. Conversion back retained the two recipient ranges. |

The tests cover this profile. A vendor PPML suite, a physical RIP and
full ISO press conformance remain unverified. The new implementation
uses the repository's [MIT license](../LICENSE). PDFBox remains a separate
Apache-2.0 dependency. The optional JPEG, profiles and reference programs
are external test inputs and tools. None is bundled with this module.
