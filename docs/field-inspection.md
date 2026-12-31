# Inspect structured fields and export metadata

[Documentation](README.md) · [Logical tags and indexes](metadata-tags.md) · [Private NOP profiles](nop-profiles.md)

To find out where a customer number is stored, first locate its field and
scope. A logical attribute (TLE) has a defined structure. A no-operation
field (NOP) can hold arbitrary bytes, including text, binary control records
or a mix of both. Keep the original file and check the producer's contract
before assigning meaning to those bytes.

## Find a field locally

1. Open a local document in the browser viewer built from this checkout.
   Expand **Inspect structured fields and metadata**. The inspector remains
   available if page rendering fails.
2. Select **NOP**, **TLE**, **IEL** or **All fields**. Enter a hexadecimal
   ID or prefix such as `D3EE` and press Enter to search from the beginning.
   **Next fields** reads another batch of up to 60 matches.
3. Select a record to see the file position and the bytes in hexadecimal,
   ASCII and IBM500. Treat simple tag previews as hints. The Java decoder
   handles inherited character sets, segmented records and private profiles.
   A damaged header stops the browser scan at its byte offset.
4. Close the document to clear the display. Screenshots, copied bytes and
   exports can disclose private values even when the printed page is blank.

## Follow the preview

Select **Follow preview page** to limit the inspector to the displayed
page, from BPG through EPG. Turning this on clears the field filters.
Use a filter such as `D3EE9B` for presentation text. Page navigation,
including [search hits](browser-rendering.md#search-page-text), refreshes
the list and clears the previous byte display. Select a field explicitly
to reveal its contents. Field positions remain absolute file offsets.

Turn following off to inspect the whole file. For a field inside a page,
**Show page** verifies the byte range against the renderer's index before
offering a jump. Fields between pages, such as a group-level NOP, have
no unique target. Page links need a working preview index. The ordinary
file scan remains independent.

## Trace a visible object

Open **Inspect structured fields and metadata** and enable **Trace objects on
the page**. Click or tap the painted text, rule, graphic, image or barcode.
The inspector verifies the offset against the current page and opens the
corresponding field. It shows the page inclusion for a shared resource
(IPO, IPS or IOB), the object start for a graphic or inline image and the
barcode data field for a symbol. Close the panel to stop tracing.

For presentation text, the reported byte identifies the length byte of the
PTOCA control, even when its chain crosses PTX fields. A combined Unicode
run points to its first control. Select the MCF or MDR row, when present,
to examine the local font mapping. IBM500 is a preview fallback. The source
code page can be unknown. A click on a character also reports its byte if a
complete single-byte TRN in one field matches the displayed run exactly.
Other runs can show up to 32 Unicode code points. A shaped glyph can represent
several characters. The trace never assigns a byte to such a glyph.

## Choose a reading policy

The existing `AfpParser` and page readers accept NOPs between fields in
supported begin/end domains. A NOP has no visible effect. Applications
can independently choose a policy for [AfpScanner](../src/main/java/io/github/carstenartur/afp/AfpScanner.java).

| Mode | When to use it | What happens on a problem |
|---|---|---|
| `COMPATIBLE` | Inventory a feed from an unfamiliar producer | Keep complete physical fields, report unexpected structure and stop on broken framing. |
| `STRICT` | Test a producer against the supported document profile | Check structure, parameters and selected references. Report warnings and throw on the first error. |
| `RECOVERY` | Inspect a damaged copy | After a framing error, look ahead up to 64 KiB for a plausible boundary. Report the skipped byte range or fail if no candidate qualifies. |

To collect several findings in a single pass, use the [print-file validator](validator.md).
It provides byte positions, specification references and a JSON report.

The parser recognizes all 98 identifiers in Table 53 of AFPC-0004-10.
Rendering and strict validation cover a subset of the architecture. A
recognized ID alone says nothing about the supported parameters. Unknown
fields can still occur at existing grammar extension points. Recovery is
heuristic and can mistake payload bytes for a header. Rendering never
enables it automatically. All three scanner modes limit nesting to 128
tracked domains. Treat callbacks as provisional until the scan succeeds.

The following Java method counts physical NOPs without logging their contents.

```java
import io.github.carstenartur.afp.AfpScanner;
import java.io.IOException;
import java.io.InputStream;

class CountNotes {
    static long count(InputStream in) throws IOException {
        long[] notes = {0};
        AfpScanner.scan(in, AfpScanner.Mode.COMPATIBLE, entry -> {
            if (entry.field().identifier() == 0xd3eeee) notes[0]++;
        }, issue -> System.err.println("Check byte " + issue.offset()));
        return notes[0];
    }
}
```

`offset()` starts at byte zero. Field ordinals, document, page group, page
and index numbers start at one and count across the stream. Zero indicates
an inactive scope. `field().write(out)` preserves the entire physical field.
`body()` includes the extension and padding when present. `payload()`
removes them. Use [AfpMetadata](../src/main/java/io/github/carstenartur/afp/AfpMetadata.java)
to join metadata segments and receive ordered records. Joined payloads
are limited to 65,527 bytes. Active inherited tags are limited to 4,096
records and 4 MiB of encoded fields. The caller owns the streams.

## Export decoded attributes

From the repository root with JDK 25 and Maven, use a private directory
for the output. The CLI creates a new file and refuses to replace an
existing one. Without a profile it exports logical tags and index elements
and leaves private NOP bytes out.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
java -cp "$cp" tools/AfpMetadataCli.java input.afp tags.json json --mode compatible --charset IBM500
java -cp "$cp" tools/AfpMetadataCli.java input.afp tags.csv csv --nop-profile archive.properties
```

For the second command create [archive.properties](nop-profiles.md) for
your record layout. Use `--infoprint-xt` for the supported RICOH records.
Profiles are opt-in. The fallback charset for logical tags is independent
of a profile's encoding. Check diagnostics on standard error for missing
or malformed records before importing the results.

JSON keeps repeated names in order and stores potentially large index
offsets and extents as decimal strings. CSV uses UTF-8 and prefixes
formula-like values with an apostrophe. Prefer JSON for exact values.
The [PDF example](pdf.md#opt-in-to-metadata) and
[Docling adapter](../tools/docling/README.md#extract-selected-metadata)
only include AFP attributes on explicit request. Review their contents
before sharing a conversion.

## Compare a reader change

Run the [compatibility check](../tools/compatibility/CheckReadCompatibility.java)
with the previous and candidate runtime class paths on the same host and
JDK. Supply directories of authorized local `.afp` files. Keep the report
private and the inputs unchanged between runs.

```sh
java -cp "$before" tools/compatibility/CheckReadCompatibility.java record baseline.tsv corpus
java -cp "$after" tools/compatibility/CheckReadCompatibility.java verify baseline.tsv corpus
java -cp "$after" tools/compatibility/CheckReadCompatibility.java nop small-document.afp
```

The check compares each previously successful result by digest and reports
new successes separately. It also checks the input set and the byte round
trip for complete physical fields. The last command inserts one NOP at a
time inside begin/end domains and compares SVG output. Use small documents
up to 1 MiB and 1,000 positions for that check. Results apply to the supplied
corpus and resource mappings.
