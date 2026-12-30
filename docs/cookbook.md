# Java cookbook for AFP print jobs

[Documentation](README.md) · [Java setup](user-guide.md) · [Production commands](production.md) · [Document Core](document-jobs.md)

Follow a three-page print job from the first field through recipient PDFs.
Each recipe links to a complete Java file you can run independently after
setup. The job includes a route tag, a private note and a four-channel image.
All data is synthetic.

| Question | Recipe |
| --- | --- |
| What arrived on disk? | [Count physical fields](#count-physical-fields) |
| Which pages belong together? | [Check recipient ranges](#check-recipient-ranges) |
| What will each recipient receive? | [Split a print job](#split-a-print-job) |
| Did the bytes, the pages or both change? | [Compare two revisions](#compare-two-revisions) |
| Does replay keep all four process channels? | [Inspect native CMYK](#inspect-native-cmyk) |

## Prepare the sample

Run these commands at the repository root in a POSIX shell with JDK 25 and
Maven 3.9 or later. Keep the same shell for the recipes below. The Maven
step can download build dependencies. The [fixture generator](../examples/MakeCookbookJob.java)
uses the JDK JPEG writer and needs no external AFP files, fonts or profiles.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
work=$(mktemp -d)
job="$work/data/job.afp"
java -cp "$cp" examples/MakeCookbookJob.java "$work/data"
printf 'Working directory = %s\n' "$work"
```

The generator creates a new directory with the original job, two revisions
and a standalone image. Keep the input files unchanged during each operation.
For a real job, confirm the producer's code page, resource mappings and
grouping convention before exporting anything.

## Count physical fields

```sh
java -cp "$cp" examples/CountFields.java "$job"
```

[CountFields.java](../examples/CountFields.java) uses `StructuredField.read`
until it returns `null` at a clean end of stream. The second column counts
each physical identifier, including unknown ones. Look for three begin-page
fields (`D3A8AF 3`) and one no-operation field (`D3EEEE 1`). The 51 fields
include the image objects and all their enclosing fields.

The loop advances by `encodedLength()`, including the leading marker.
If a field is truncated, the exception identifies its zero-based start
offset and retains the underlying I/O error. No partial counts are printed.
Use [field inspection](field-inspection.md#choose-a-reading-policy) to follow
nesting and [validation](validator.md) for rule-specific diagnostics.
Physical framing alone cannot establish that the job is printable.

## Check recipient ranges

```sh
java -cp "$cp" examples/ScanGroups.java "$job"
```

```text
document=1 group=1 pages=1-2 route=true
document=1 group=2 pages=3-3 route=true
```

[ScanGroups.java](../examples/ScanGroups.java) calls `AfpGroups.scan` with
IBM500 and selects only `TLE:Route`. The output confirms the tag exists
without printing its value. Use `AfpGroups.scan(path)` to read ranges alone.
For private notes, explicitly select a `NOP:` key and supply a fresh
[decoder](nop-profiles.md) for each job. The first group contains
one record matching the [archive profile](nop-profiles.md#select-a-profile).

Pages are one-based and ranges are inclusive. This recipe assumes one
recipient per outermost named page group. Nested groups stay with their
parent. Selected tags must be direct group attributes. A tag on a page
does not qualify. A duplicate selected key fails the scan. A missing key
leaves the attribute absent, so reject missing routes yourself if delivery
depends on them. The scanner rejects empty outer groups and ungrouped pages.

## Split a print job

```sh
java -cp "$cp" examples/SplitRecipients.java "$job" "$work/parts"
cat "$work/parts/index.csv"
```

[SplitRecipients.java](../examples/SplitRecipients.java) calls `AfpBatch.split`
with a new destination under a private parent. Expect `part-000001.pdf`
with pages 1–2 and `part-000002.pdf` with page 3. Both `index.csv` and
`index.json` record ranges and SHA-256 digests. Check the digest against the
corresponding PDF from the same output directory.

The splitter indexes the input and renders it with shared resources in
scope. It checks the input digest again before publishing the directory.
Reusing the destination fails. The example uses `AfpGroups.Selection.NONE`
to keep recipient attributes out of both manifests. The PDFs themselves can
still contain private information.

The sample is image-only, so `null` suffices for the font and `false` selects
ordinary PDF. For text supply a trusted, embeddable TrueType font. For
other inputs review [resource libraries](user-guide.md#supply-an-afp-resource-library),
[archival export and tag selection](production.md#separate-recipients)
and [preflight](production.md#rehearse-pdf-output).

## Compare two revisions

```sh
java -cp "$cp" examples/CompareJobs.java "$job" "$job"
java -cp "$cp" examples/CompareJobs.java "$job" "$work/data/revision.afp"
java -cp "$cp" examples/CompareJobs.java "$job" "$work/data/darker.afp"
```

[CompareJobs.java](../examples/CompareJobs.java) calls `AfpComparison.compare`
with default options of 96 dpi, zero RGB tolerance and no masks.

| Right-hand file | `identical()` | Changed pairs | What to investigate |
| --- | --- | --- | --- |
| Original | `true` | 0 | All measured properties agree. |
| `revision.afp` | `false` | 0 | Only the NOP byte changed. Both stream and metadata fingerprints differ. |
| `darker.afp` | `false` | 1 | The black band changed on page 3. Check the pixel rectangle and the resource fingerprint. |

The example prints results and exits normally on a difference. For a build
that must fail on differences use the [strict comparison command](production.md#compare-a-migration).
Pages are paired by position. Compare the two page counts to catch a
missing tail. `changedPairs()` counts all changed pairs, while `pages()`
lists details for at most 200. A size change skips pixel comparison.
Two visually equal RGB previews can hide different CMYK separations.

## Inspect native CMYK

```sh
java -cp "$cp" examples/InspectCmyk.java "$work/data/image.afp"
```

```text
8x8 first C=64 M=128 Y=32 K=96 alpha=255
Verified process samples = 64
```

[InspectCmyk.java](../examples/InspectCmyk.java) passes one image object
from BIM through EIM to `AfpPageReader.readImage`. For a full print job use
[the page reader](user-guide.md#render-or-transform). Check `hasCmyk()` first.
`ink(y * pixelWidth + x)` returns four unsigned bytes packed as
`0xCCMMYYKK`, starting at the top left. The high byte is cyan. Read
opacity separately with `alpha(index)`.

The example wraps the image in a `DocumentPage` and runs it through
`DocumentJob`. Its canvas overrides `processPixels(Page.ProcessImage)`
to compare each borrowed sample and its alpha with the decoded image
during replay. The default canvas implementation passes an RGB preview
to `pixels`. This audit rejects that fallback and ignores placement because
it checks the original sample grid.

The check ends at the canvas. For actual press output review
[which separations survive](production-pdf.md#which-separations-survive),
match the [input profile](user-guide.md#cmyk-image-profiles) to the printing
condition and [check the finished file](production-pdf.md#check-the-finished-file).

## Verify the recipes

After the Maven step above, run the [local check](../tools/check-cookbook.py)
with Python 3 and the JDK on your path.

```sh
python3 tools/check-cookbook.py
```

It compiles the examples with `-Xlint:all -Werror`, generates fresh inputs,
validates the original job and checks both manifests, PDF page counts,
digests, comparison reports and native samples. It also checks that a
truncated job, a reused destination and a full document passed as a
standalone image fail. The check uses a temporary directory, removes it on
exit and makes no downloads. The manual examples leave `$work` for inspection.
