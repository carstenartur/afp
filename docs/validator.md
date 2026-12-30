# Validate output from an AFP writer

[Documentation](README.md) · [Inspect structured fields](field-inspection.md) · [Grammar](../src/main/antlr4/io/github/carstenartur/afp/internal/ModcaParser.g4) · [Java API](../src/main/java/io/github/carstenartur/afp/AfpValidator.java)

Use the validator to locate a defect in a generated print file before sending
it to a printer. It checks a **subset of the MO:DCA print-file rules**.
A clean report does not certify conformance, guarantee a particular printed
appearance or establish that a printer has the required fonts.

## Find the byte in the browser

1. Open a local AFP file in the [advanced viewer](https://carstenartur.github.io/afp/viewer.html).
   Choose **Validate document** and **Run checks**. This works even if the
   page preview fails. **Stop** cancels the check.
2. Select a finding. Compare **Found** with **Expected**, read the suggested
   correction and follow the reference to the relevant printed page. The
   viewer accounts for the front matter in the MO:DCA PDF.
3. Choose **Inspect byte** to reveal up to 64 local bytes. The highlighted
   byte is the parameter, the start of the field or the point where a
   missing value was expected. Selecting another finding hides the bytes.
4. Choose **Download JSON report** to keep the findings. Check the output
   again after changing the writer. Closing the document clears the panel.

To see which sections have findings, open [Contents](browser-rendering.md#navigate-a-print-job).
Counts include descendants. A page finding also contributes to its group
and document count. Findings outside a document remain in the full report.

The worker runs the Java checks compiled to JavaScript by TeaVM. It reads
local file slices and accepts files smaller than 2 GiB. Validation neither
uploads the input nor follows embedded URLs. Opening a specification link
visits the AFP Consortium website. Hex views can reveal private values.
Reports omit field payloads, names, text and NOP contents. They still
reveal document structure, positions and selected numeric values.

## Reproduce a finding

A writer emits a 19-byte BDT followed by a 17-byte BPG and a 17-byte BAG.
Its page descriptor starts at byte 53. Adding the nine-byte physical header
and the two unit-base bytes locates the first byte of `XpgUnits` at **64**.

| Report property | Example |
| --- | --- |
| Code and severity | `AFP-PGD-003` · `ERROR` |
| Location | Document 1, page 1, `File/BDT/BPG/BAG` |
| Physical field | #4 · `PGD` · `D3A6AF` · offset 53 |
| Parameter | `XpgUnits` · offset 64 · actual 0 · expected 1 through 32767 |
| Reference | [AFPC-0004-10, printed p. 310, exception X'06'](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf#page=342) |

Check the writer's unit conversion. For example, 300 units per inch with
the ten-inch base gives 3000 units per base. Write `0B B8` in big-endian
order and check the page dimensions against the same scale. The
[regression test](../src/test/java/io/github/carstenartur/afp/AfpValidatorTest.java)
also covers a parameter in a later segment with an extended header.

## Run in a build

Use JDK 25 and Maven 3.9 or later from the repository root. Replace
`job.afp` with the generated file. Omit `--json` for text output.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" tools/AfpValidate.java job.afp --json > validation.json
```

The [command](../tools/AfpValidate.java) exits with 0 for a complete pass
(including warnings), 1 for an error or incomplete check and 2 for usage
or I/O problems. Preserve the JSON even on exit 1. Treat an incomplete
scan as a failed check.

```java
import io.github.carstenartur.afp.AfpValidator;
import java.io.IOException;
import java.io.InputStream;

class CheckPrintFile {
    static boolean check(InputStream input) throws IOException {
        var report = AfpValidator.validate(input, 50);
        for (var issue : report.issues()) System.err.println(issue.describe());
        return report.valid();
    }
}
```

The caller owns the stream. Use `report.json()` for the same versioned
report as the browser and CLI. Use `AfpScanner.Mode.STRICT` when you need
physical field callbacks and want an exception on the first error. Warnings
go to the diagnostic callback. Treat all output as provisional until the
scan returns. For input from an unfamiliar producer, start with the
[compatible reader](field-inspection.md#choose-a-reading-policy). Rendering
never turns on these producer checks automatically.

## Interpret the JSON

| Version 1 key | Meaning |
| --- | --- |
| `version`, `profile` | Schema number and scope of the checks |
| `fields` | Number of physical records examined, including segments |
| `complete` | The physical scan reached the end of the input |
| `truncated` | The report reached the requested finding limit |
| `valid` | Complete scan, no truncation and no errors |
| `issues` | Findings in detection order. Use `code` and `severity` for automation. Display text may change. |

Each finding includes `message`, `hint`, `actual`, `expected`, `reference`,
`path`, `field`, `id`, `document`, `page`, `ordinal`, `offset` and
`byteOffset`. Field, document and page numbers start at one and count across
the stream. Zero means no active document or page. Byte positions start at
zero and refer to the original input. For a segmented field, the location
identifies the physical part that carries the parameter. A missing field
can point to the following record or EOF.

## Coverage and limits

The [annotated grammar](../src/main/antlr4/io/github/carstenartur/afp/internal/ModcaParser.g4)
uses printed pages and figures from [MO:DCA edition 10 and FOCA edition 6](provenance.md#reference-map).
The grammar retains reader extensions. The strict profile checks extra
constraints on logical fields during the same pass.

| Area | Examples of implemented checks | Diagnostic examples |
| --- | --- | --- |
| Physical structure | Length, flags, extension, padding, segment continuity and known IDs | `AFP-SFI-001`, `AFP-SEG-001` |
| Document structure | Print-file wrapper, index elements, scope, paired names, field order, environment and descriptor counts | `AFP-PAIR-001`, `AFP-AEG-002`, `AFP-MEDIUM-001` |
| Parameters | Page and object dimensions, coordinates, orientations, reserved bytes and position IDs | `AFP-PGD-003`, `AFP-OBP-004` |
| Triplets | Selected lengths, applicability, duplicates, required names and values, resource types and object classification | `AFP-TRP-004`, `AFP-BRS-002` |
| References | Font IDs in mappings and SCFL, double-byte font sections and included page mappings | `AFP-FONT-001`, `AFP-W-FONT-002`, `AFP-IPG-004` |

A single ANTLR mismatch produces `AFP-SYNTAX-001`. The grammar stops at
that point. Independent checks continue on complete records while their
boundaries are known. Fix the earliest cause and rescan because one missing
field can cause several later findings. Invalid framing stops the scan
without guessing a new boundary. Underlying stream errors propagate.

The default report limit is 200 findings, configurable from 1 to 200.
The parameter checker limits cascades to eight errors and eight warnings
per logical field. Local safety limits are 128 nested domains and 4096
parts or 1 MiB per segmented payload. These limits can stop validation
of otherwise readable input.

The profile does not validate every MO:DCA triplet combination, object
content architecture, historical interchange set or device-specific rule.
Font and page checks use the mappings in the stream. An unresolved font
can depend on device defaults. External resource libraries are never opened.
Private NOP data stays opaque. Use a [separate NOP profile](nop-profiles.md)
when you know its format.
