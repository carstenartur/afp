# Compare two AFP jobs in the viewer

[Documentation](README.md) · [Local viewer](browser-rendering.md) · [Field inspector](field-inspection.md)

Open the [viewer](https://carstenartur.github.io/afp/viewer.html) and choose an AFP
file. Open **Compare AFP files** and choose the second job. Both files stay
in this tab. The first job controls navigation, search, validation and PDF
export. Each file consumes its own resource selection. For a test with the
same external fonts or CMYK profile, select them again before opening the
second file.

## Review a page

Use the page controls or Contents to jump to the same page number in both
jobs. The viewer reports different page counts. If the second job lacks the
current page, the first preview remains visible. Inserted pages can shift all
subsequent comparisons. To inspect extra pages at the end of the second job,
open it first.

For insertions, reordering or a migration to another format, first
[align the pages on the JVM](ppml.md#align-pages-across-formats).
The CSV maps page numbers across AFP, PPML and PDF jobs.

- Pink marks changed pixels. Raise **RGB tolerance** to ignore channel
  differences up to the selected value, from 0 to 255. A pixel counts once
  if any channel exceeds that value.
- Use **Split** to drag the divider across the page or use the slider with
  the arrow keys. The first rendering is on the left.
- To ignore a timestamp in the upper right, try `75 0 100 8` in **Ignore
  rectangle**. The four numbers specify left, top, right and bottom as
  percentages from the upper left. The blue region is excluded from pixel
  counts. Clear the box to check the whole page again.
- Decoded text and structured fields are compared independently of pixel
  settings. Expand **First text change** to inspect a short excerpt from
  each file. These can contain private information.

## Check the whole job structure

Select **Check job structure and tags** to scan document, named group and
page boundaries (BDT, EDT, BNG, ENG, BPG and EPG), tags (TLE and IEL) and
raw NOPs in file order. The scan stops at the first difference and offers
a page jump where possible. It reports field names and positions without
revealing private payloads. **Stop check** cancels the scan. A changed
timestamp inside a NOP will trigger a finding even when both pages look
identical.

Each field check compares the identifier, flags, length and bytes following
the eight-byte introducer. It ignores the two reserved introducer bytes.
Page checks use the indexed page ranges. The job scan filters out other
fields and reads at most two million fields per file. It does not render
every page or compare the full contents of resource libraries.

## Interpret the result

The viewer aligns the upper left corners at a common scale of up to 96 dpi.
It lowers the resolution for large sheets to target 1.5 million pixels per
image and limit each axis to 4,096 pixels. Smaller pages receive white
padding. Different physical sizes are reported separately. Both previews
use the same rendering engine, so a match can miss a shared rendering
error. Verify representative output against an independent reference.

Only the current page pair is displayed. The second job has its own worker,
page index and resource caches. **Remove second file**, closing the panel or
opening another primary job releases that worker and clears local results.
