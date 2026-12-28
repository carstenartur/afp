# External AFP corpus

See the [Rafptor comparison](rafptor-comparison.md) for the rights review of 34 candidates, results for 20 verified inputs and the offline regression check.

Candidate sources (public access does not imply redistribution permission):

- https://fileformats.archiveteam.org/wiki/AFP — linked zipped AFP sample.
- https://readafp.com/inspect-sample/goca_demo — GOCA example, 677 bytes, 31 fields.
- https://readafp.com/inspect-sample/overlay_demo — overlay example, 716 bytes, 21 fields.
- https://github.com/yan74/afplib — samples and test data candidates.
- https://github.com/afpdev/alpheusafpparser — test_dir candidate; repository GPL-3.0.
- https://www.afpconsortium.org/freeafptools.html — independent tools directory.

Before importing each binary, establish exact source URL and revision, fixture-specific
license, SHA-256, expected page count and supported feature categories. Do not copy
fixtures of uncertain provenance into the repository. Keep external downloads
opt-in, bounded and checksum-verified. Record parser rejection separately from
rendering differences; never silently skip unsupported content.

Apache FOP generated fixtures complement rather than replace existing public files.
The linked candidate binaries above are separate from CI-generated FOP fixtures.

## Fixture admission policy

Maintain two separate tracks:

1. Permanent regression corpus: admit only files with verified fixture-specific
   redistribution rights compatible with this repository. Preserve notices,
   attribution, source revision and checksum. Repository-level licensing alone
   is insufficient where sample provenance is unclear.
2. One-off external compatibility evaluation: use lawfully obtained files only
   where applicable terms permit testing. Non-MIT licensing alone is not a
   reason to exclude a file from this track. Do not commit the binaries, publish
   their rendered contents, upload them to CI artifacts, or add automatic CI
   downloads without separate permission. Record only permitted metadata,
   feature coverage, error categories and aggregate results.

Unknown rights are not permission. Do not bypass access restrictions.
Generated Apache FOP fixtures remain a separate reproducible test track.

## First FOP interoperability failure

[Diagnostic CI](https://github.com/carstenartur/afp/actions/runs/51847244819).
The generated two-page document is structurally readable but rejected before
the first page is delivered. MCF group bytes:

```
00220c028600c3f0c8f2f0f0c2f00c028500e3f1e5f1f0f5f0f00426000004240501
00220c028600c3f0c8f2f0f0f0f00c028500e3f1e5f1f0f5f0f00426000004240502
```

PTD body: `0000096009600007c0000af60000`.

The current MCF reader accepts only FQN type 0x84. The fixture uses
types 0x86 and 0x85, triplet 0x26, and local identifier 0x24.
Verify semantics against MO:DCA and PTOCA references before implementing
typed mappings. Preserve character-set/code-page identity separately;
do not silently substitute an arbitrary font or ignore unknown triplets.

## Typed mapping milestone

[CI evidence](https://github.com/carstenartur/afp/actions/runs/51848050888)
at revision 0702e1f3cac439b13f3f953191f45606fca7b82b:
the generated document now reaches explicit resource lookup and fails with
`Unresolved coded font: C0H200B0/T1V10500`, rather than rejecting the
mapping syntax. Java CI and streaming load passed. No page was delivered.
Next: establish actual code page mapping and character-set metrics from
permitted authoritative sources; do not treat a substitute font as conformance.

## Diagnostic progression

[CI run](https://github.com/carstenartur/afp/actions/runs/51849271149): strict resource resolution still rejects missing fonts. The explicitly non-conformant substitute-font probe advances to unsupported field D3B19B (PTD). Neither probe delivers a page. Implement PTD semantics against the specification rather than ignoring the field. The generated PTD body is recorded above.

## First complete diagnostic page traversal

[CI run 51850568139](https://github.com/carstenartur/afp/actions/runs/51850568139), commit 1babf2d3ef4a3fba2a33ce379796c3a8f9e1243f: the generated two-page FOP document reports `AFP semantic status=accepted pages=2` with explicitly approximate AWT advances and unverified IBM500 substitution. Strict resource resolution still fails. Java CI passed; streaming load was cancelled. This establishes traversal of this fixture only, not text fidelity, rendering equivalence or AFP conformance.

## Independent PDF word geometry baseline

[CI run 51851476110](https://github.com/carstenartur/afp/actions/runs/51851476110), commit 91a3541: all 13 words match in order. First horizontal anchors differ by +0.008 pt on both pages. Page 1 maximum absolute horizontal error is 19.189 pt (last invoice word); page 2 maximum is 3.442 pt. Baseline minus PDF word bottom is -2.542 pt at both first anchors; these are different geometric quantities. Approximate AWT advances and unverified SVI semantics remain confounding factors. Do not treat successful traversal as layout equivalence. Next compare controlled Helvetica metrics and trace SVI parameters independently before changing production semantics.

## Controlled substitute font experiment

[CI run 51851725946](https://github.com/carstenartur/afp/actions/runs/51851725946), commit 9845c6d: Java resolved Liberation Sans explicitly. Both pages passed diagnostic content checks. Reconstructing PDF anchors from baseline positions and logged deltas gives maximum absolute horizontal errors of approximately 0.532 pt on page 1 and 0.021 pt on page 2, versus 19.189 and 3.442 pt with logical SansSerif. This is a roughly 97.2% reduction in worst error, without production interpreter changes. Values are reconstructed from rounded logs; direct automated comparison remains to be added. Substitute metrics and IBM500 are not proof of original AFP resource fidelity.

## Automated horizontal geometry gate confirmed

[CI run 51851990230](https://github.com/carstenartur/afp/actions/runs/51851990230), commit 13eeda6: direct automated PDF comparison confirms maximum absolute horizontal errors of 19.189/3.442 pt (SansSerif) and 0.532/0.021 pt (Liberation Sans), pages 1/2 respectively. All 13 words pass the 1 pt gate with Liberation Sans. Java CI and streaming load passed. Strict font resolution remains unresolved. This supersedes the earlier reconstructed estimates, not the stated conformance limitations.

## Independent baseline geometry gate confirmed

[CI run 51852348079](https://github.com/carstenartur/afp/actions/runs/51852348079), commit c071f1a: MuPDF character-origin comparison confirms maximum absolute baseline errors of 0.147 pt (page 1) and 0.058 pt (page 2). Horizontal maxima remain 0.532/0.021 pt. All 13 words pass both 1 pt gates with Liberation Sans; Java CI passed. Strict original font resolution still fails. This is diagnostic geometric agreement for the generated fixture, not visual equivalence or general AFP conformance.

## SVG visual comparison baseline

[CI run 51852791109](https://github.com/carstenartur/afp/actions/runs/51852791109), commit 2eb8e1a: PDF and SVG raster dimensions match exactly at 1191 x 1684 pixels (144 dpi). Page 1: 4608/2005644 differing luminance pixels, ink IoU 0.709302, reference bounds (113,115,460,163), SVG bounds (113,116,459,163). Page 2: 1195/2005644 differing luminance pixels, ink IoU 0.643113, reference bounds (114,115,254,138), SVG bounds (114,116,254,139). All bounding box edges differ by at most one pixel. Java CI and streaming load passed. These metrics do not establish visual equivalence; inspect generated crops and isolate rasterizer/font differences before setting a pixel-level quality gate.

## Common final rasterizer experiment and backend inventory

[CI run 51853162047](https://github.com/carstenartur/afp/actions/runs/51853162047): SVG converted to PDF by librsvg and rasterized by Poppler at 144 dpi gives ink IoU 0.722496 (page 1) and 0.961580 (page 2), versus 0.709302 and 0.643113 with direct SVG rasterization. The conversion changes more than the final rasterizer alone, so this is not a pure causal isolation. Production rendering source inventory identifies SvgRenderer, Java2DRenderer and RasterRenderSession; no dedicated PDF renderer is listed. Do not describe the librsvg PDF conversion as a native AFP PDF backend.

## Java2D rendering hint experiment

[CI run 51853690306](https://github.com/carstenartur/afp/actions/runs/51853690306), commit 146bb62: at 72 dpi, default Java2D ink IoU is 0.231675/0.214834 (pages 1/2). Explicit text antialiasing and fractional metrics together improve it to 0.404297/0.396947, absolute gains 0.172621/0.182113. Java CI and streaming load passed. Production defaults unchanged. Separate the two hints in a factorial experiment and benchmark equal workloads before choosing a production default; visual equivalence remains unproven.

## FOP layout and image interoperability

The interpreter accepts explicit PTOCA DIR/DBR rules, print-file-level inline IOCA
image resources, and unrotated page-coordinate Include Object references with
explicit object-area size and measurement units. The grammar recognizes the
resource, image, text and environment envelopes rather than treating them as
opaque fields. IOCA parameter framing is independent of IPD boundaries, and
supports additive eight-bit grayscale and explicit eight-bit RGB components.
The FOP fixture explicitly selects RGB for the RGB comparison and additionally
exercises FOP's default grayscale output. Both compare image placement and
the asymmetric pixel pattern against the independent PDF.

References:
- AFP Consortium PTOCA Reference, AFPC-0009-04, DIR/DBR and control sequence summary:
  https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ptoca-reference-04.pdf
- MO:DCA Reference, AFPC-0004-10, resource groups, IOCA OEG, IOB and mapping options:
  https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf
- IOCA Reference, edition 07, IDE Structure and image data:
  https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ioca-reference-07.pdf
- FOP 2.11 AFP renderer configuration (default grayscale vs explicit color):
  https://xmlgraphics.apache.org/fop/2.11/output.html

This is not full AFP conformance: native FOCA glyph resources, additional
resource types/scopes, nonidentity object orientations, additional mapping
options and tiled/advanced IOCA formats remain outside this subset. The
strict generated-font probe must fail with a typed unresolved-font error
for the exact externally referenced resource; substitute font tests remain
explicit diagnostics, not native FOCA rendering.

## Local afplib comparison, 26 December 2026

Compared AFP for Java afc5c73 with org.afplib:afplib:0.0.15 using Java 25.
The 12 .afp files in [the pinned upstream tree](https://github.com/yan74/afplib/tree/770eec9e745199cee5c69fddfaae595defa9e59f)
contain 238 fields. All field ID sequences matched. Reading and writing
with StructuredField reproduced each input byte for byte. This does not
test the decoding of field bodies by afplib or compare throughput.

Only start.afp and ende.afp contain a Begin Page field. Both fail our
document grammar before a page is delivered. Their leading resource groups
contain D3A8CD after D3A8CE, outside the alternatives in ModcaParser.resource.
Check the resource semantics before extending that production. Do not ignore
unhandled resources. Of the ten files without pages, hello.afp and
asciiComment.afp passed structural parsing. Standalone resources and fragments
are not complete print jobs. No rendering accuracy claim follows from these results.

To reproduce, use a clean checkout of the linked revision as REF and place
afplib 0.0.15, org.eclipse.emf.common, org.eclipse.emf.ecore and
org.eclipse.emf.ecore.xmi 2.10.1 and slf4j-api 1.7.36 jars in LIB.
Keep these local and outside the AFP source tree. Run from this repository
on a POSIX host after checking the input provenance.

```sh
test "$(git -C "$REF" rev-parse HEAD)" = 770eec9e745199cee5c69fddfaae595defa9e59f || exit 1
mvn compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
java -Xmx256m -cp "target/classes:$(cat target/classpath.txt):$LIB/*" tools/CompareFields.java \
  "$REF"/HelloWorld/*.afp "$REF"/*/testdata/*.afp
```

## Form and overlay follow-up

The earlier two page failures now render locally with Java 25 (SVG and
Java2D) and the indexed TeaVM reader in Chromium. Each sample has one
595.2 by 841.8 pt page, four rules, eight label runs and one 18 by 18
Data Matrix. A separate zxing-cpp decoder recovered the original 34 digits
from all six rasterizations. At four pixels per point the measured text
bounds in Chromium differed by at most one pixel between Java SVG and
the browser preview. This comparison checks the source content and backend
agreement. There is no independent printer raster for these pages.

After building and unpacking the browser package with tools/teavm/build.sh
and tools/teavm/check_pack.py, use Python with Playwright, Pillow and
zxing-cpp and the pinned afplib checkout above. Set CHROME_BIN if needed.

```sh
python3 tools/teavm/check_external_overlays.py "$REF/org.afplib.samples/testdata"
```

The check verifies both SHA-256 digests, reads local files in Chromium,
and compares the decoded symbols with the input. It never adds AFP files,
embedded fonts or rendered pages to the release.

## Independent overlay comparison

Use the same packaged browser build and Python environment as above, with
segno installed and a separate checkout of https://github.com/bone1966/readAFP
at 22938322e4b8bee340d63a8e0a707532c914de53.

```sh
PYTHONPATH="$READAFP/src" python3 tools/teavm/check_external_overlays.py \
  "$REF/org.afplib.samples/testdata" --compare-readafp
```

The two AFP interpreters independently generate SVG. Chromium rasterizes
both at four pixels per point. For both pages the page dimensions and
eight labels agree. The largest displacement along either axis was 0.240 pt
for label origins and 0.300 pt for the edges of the four rules. The check
allows 0.25 and 0.31 pt respectively to accommodate rounding.

| Sample | Raw ink intersection / union | Size-adjusted diagnostic |
| --- | ---: | ---: |
| start.afp | 6.884% | 14.324% |
| ende.afp | 8.420% | 38.096% |

Ink means grayscale below 140. These ratios measure pixel overlap across
the entire page and depend on the available fonts. They cannot establish
accuracy. The raw comparison preserves readAFP's SVG content. In a separate
diagnostic pass we scale only its text sizes by 300/1440. The overlays use
300 units per inch. MO:DCA Reference AFPC-0004-10, Data Object Font
Descriptor triplet X'8B', specifies vertical font size in 1/1440 inch.
Values 480 and 960 therefore yield 24 and 48 pt, as in our output.
readAFP produces 115.2 and 230.4 pt and omits the Data Matrix in both
samples. Residual raster differences remain unresolved. Keep the independent
barcode decode and treat pixel overlap as informational.

A second local trial with https://github.com/lumpchen/xafp at
01c50f7c074a3fe5d99b8c6c0ffefc6adf8c6826 failed on both files in
MapDataResource with unknown triplet X'50' before rasterization.

## Isolating overlay differences at 288 dpi

The optional flags can run together or separately. Use the xAFP revision
above, a local JDK and zxing-cpp with create_barcode support.

```sh
PYTHONPATH="$READAFP/src" python3 tools/teavm/check_external_overlays.py \
  "$REF/org.afplib.samples/testdata" --compare-readafp --xafp-jar "$XAFP/dst/xafp.jar"
```

The stock xAFP JAR renders temporary derivatives only. The adapter omits
the unsupported barcode object, removes X'50' from each MDR group, maps
Arial Regular to the embedded full name Arial and explicitly sets zero
overlay rotation. It preserves PTOCA, font data and font sizes. xAFP
warns on C1, D1 and D9 and misses the lower strip of the corner marks.
Only text is compared. Each row is a separate measurement, without
registration or translation. At 288 dpi the maximum bounding edge difference
between browser and xAFP was 1 px for START and 2 px for ENDE.

| Text ink IoU with xAFP JPEG | START | ENDE |
| --- | ---: | ---: |
| TeaVM SVG in Chromium | 90.48% | 92.56% |
| Java SVG in Chromium | 95.69% | 94.24% |
| Java2D PNG | 95.40% | 94.59% |

The script checks the browser output. The two Java rows were measured
separately with the same mask and text_region functions. For the original
files the browser check also compares each of 324 module centers at the
expected page coordinates against a fresh ZXing-C++ encoding. This complements
decoding, although both encoders belong to the ZXing family.

The following cumulative diagnostic uses the readAFP SVG after the raw
measurement, with the barcode and corner marks excluded from both masks.

| Text ink IoU with TeaVM | START | ENDE |
| --- | ---: | ---: |
| Correct size, Chromium fallback Liberation Serif | 12.78% | 37.11% |
| Use the already loaded embedded Arial | 52.53% | 97.89% |
| Disable automatic kerning | 97.70% | 97.89% |
| Keep original absolute PTOCA moves | 100% | 100% |

readAFP truncates each overlay coordinate and rule dimension to the page
grid (300 to 240 units/in). This also explains the right rule ending at
(1936 + 47) × 0.3 = 594.9 pt instead of (2421 + 59) × 0.24 = 595.2 pt.
The final diagnostic shares the font and browser rasterizer. It isolates
the text differences and cannot certify a printer raster. The unmodified
readAFP scores above remain the baseline.

## Graphics and external page segments

The opt-in probe uses six more digest-pinned files from the same
[readAFP revision](https://github.com/bone1966/readAFP/tree/22938322e4b8bee340d63a8e0a707532c914de53/testdata).
Two are complete GOCA examples. The other four are Apache FOP resource
fixtures under github-samples/fop. The script constructs an including page
locally. It also checks two existing afplib documents with their first
resource group moved into a separate file. External data stays outside Git.

After the Java build, browser package check and Python environment setup
above, install PyMuPDF and use Apache FOP 2.11 on the classpath FOP_CP.
AFP_CP must contain the compiled Java classes and their runtime dependencies.
The POSIX example assumes the classpath from the README quick start.

```sh
export AFP_CP="target/classes:$(cat target/classpath.txt)"
fixtures=src/test/resources/interoperability
java -cp "$FOP_CP" org.apache.fop.cli.Main -c "$fixtures/fop-color.xconf" \
  -fo "$fixtures/fop-goca.fo" -afp target/graphics.afp
java -cp "$FOP_CP" org.apache.fop.cli.Main -fo "$fixtures/fop-goca.fo" -pdf target/graphics.pdf
java -cp "$FOP_CP" org.apache.fop.cli.Main -c "$fixtures/fop-color.xconf" \
  -fo "$fixtures/fop-lines.fo" -afp target/lines.afp
java -cp "$FOP_CP" org.apache.fop.cli.Main -fo "$fixtures/fop-lines.fo" -pdf target/lines.pdf
PYTHONPATH="$READAFP/src" python3 tools/teavm/check_external_graphics.py \
  "$READAFP/testdata" target/graphics "$REF/org.afplib.samples/testdata" target/lines
```

Local results on Java 25 and Chromium, 26 December 2026

- Three valid segment fixtures each matched all 121,600 pixels from
  independently unpacked 608 × 200 MSB-first image data in both SVG outputs.
  Both readers rejected the fourth fixture's mismatched EPS name.
- START and ENDE matched the original inline SVG in each reader after
  externalization. The comparison normalizes browser font handle UUIDs.
- All eleven graphics had identical Java and browser vector bounds. Against
  readAFP the first four differed by at most 0.20 pt. readAFP filled the
  full ellipse. Our output strokes it because it is outside an area.
- On the seven partial arcs, readAFP's largest bounds difference was 4.1641 pt.
  Its semicircle SVG rounds the radius from 1555 to 1560 and the right
  endpoint from 3715 to 3720. The resulting SVG arc has a different center.
  Sampling the source arc matrices at 4097 angles per arc gave a maximum
  bounds difference below 0.001 pt against our paths. This compares geometry
  before page clipping. The last arc extends beyond the sheet. Label font
  fidelity is outside this check. The Java probe supplies an IBM500 fallback.
- Apache FOP generated AFP and PDF from identical FO. All three RGB colors
  agreed. Maximum geometric edge differences were 0.15 pt for the rectangle,
  0.25 pt for the polyline and 0.35 pt for the ellipse. The PDF stroke is
  2 pt. The AFP order specifies a multiplier of five. Our one-unit normal
  width at 240 units/in gives 1.5 pt. These are geometry checks, with no
  claim of pixel equality or printer certification.

With the FOP 2.11 default correction factor of 2.5 (AFPPaintingState and
AFPGraphics2D), 0.4 pt per multiplier unit recovers the PDF's 2 pt stroke.
The second FO adds a rounded rectangle and two polylines. In both readers,
widths agree with PDF at 1.5, 3 and 2 pt and maximum bounds differences
are 0.15, 0.25 and 0.25 pt respectively. FOP converts the PDF patterns
[9, 9] and [1, 3] to GOCA types 1 and 2. The check expects [0, 6] and
[6, 6] pt from AFPC-0008-03 p. 30. Pattern equality with PDF would be
incorrect for those AFP orders. The PDF is a parallel export, not a
rasterization of the AFP stream.

### Local SVG timing diagnostic

Use the pinned readAFP checkout above and the same two single-page inputs.

```sh
set -- "$READAFP/testdata/goca_arc_sample.afp" "$READAFP/testdata/goca_sample.afp"
java -Xmx256m -cp "$AFP_CP" tools/GocaTiming.java "$@"
PYTHONPATH="$READAFP/src" python3 tools/goca_timing.py "$@"
```

Both probes read bytes once and time parsing through SVG string generation.
Each process warms up for five batches, then reports the median of nine
200-page batches. Three local runs on 26 December 2026 gave 79–84 µs/page
on Java 25 and 215–233 µs/page on readAFP. These inputs are tiny, the SVGs
differ, and the measurements exclude startup, disk access, browser work and
rasterization. They cannot establish production throughput.

## Large graphics checks

Use the same Java, packaged browser, Apache FOP 2.11 and Python setup as
above, plus NumPy. XAFP points to the local checkout of
[xAFP 01c50f7](https://github.com/lumpchen/xafp/tree/01c50f7c074a3fe5d99b8c6c0ffefc6adf8c6826/src/test/resources/testcases/xafp).
The graphics check verifies three source hashes and three JPEGs. The full-page check verifies all three sources and the ordered JPEG baseline sets.
No third-party document needs to be committed or uploaded.

```sh
python3 tools/large_goca.py target/large.fo
python3 tools/large_goca.py target/dense.fo --dense
for name in large dense; do
  for format in afp pdf; do
    java -cp "$FOP_CP" org.apache.fop.cli.Main \
      -c src/test/resources/interoperability/fop-color.xconf \
      -fo target/$name.fo -$format target/$name.$format
  done
done
python3 tools/teavm/check_large_graphics.py \
  "$XAFP/src/test/resources/testcases/xafp" target/large target/dense
python3 tools/teavm/check_xafp.py "$XAFP/src/test/resources/testcases/xafp"
```

Local results on Java 25 and Chromium, 26 December 2026

| FOP input | AFP bytes | Pages | Paths | Max bounds difference from PDF |
|---|---:|---:|---:|---:|
| large | 282,444 | 256 | 1,536 | 0.2500 pt |
| dense | 1,221,964 | 256 | 2,048 | 0.2989 pt |

The same two readers rendered every page, including the changing colors
and positions. The dense variant adds 512 polylines rotated four degrees
by FOP. Comparing all 153,600 vertices to PyMuPDF coordinates gave a
maximum per-axis error of 0.298845 pt at 240 units/in. The PDF uses a
parallel FOP export. It does not validate the AFP encoding independently.
Four separate synthetic controls exercise rotated MGO placement, text,
markers, patterns, gradients, page ID isolation and image resolution.

| Original xAFP file | Bytes | Pages | Structured fields | Verification |
|---|---:|---:|---:|---|
| fillet.AFP | 1,142,649 | 5 | 277 | Full pages, raw round trip and all eight isolated GOCA objects |
| _provini.afp | 1,621,713 | 136 | 2,804 | Full pages and raw round trip |
| _provini (1).afp | 2,154,580 | 152 | 3,373 | Full pages and raw round trip |

FieldCheck decodes and rewrites every structured field and compares the
stream hash with the original. XafpPages renders every original page with
Java2D at 96 dpi. Chromium opens each original and inserts every page SVG
into the DOM. The check compares image counts and the presence of drawing
elements on each page. The JVM run opts into eight million outline segments.
Both backends use a GOCA normal width of 0.4 pt when unspecified.

### Full-page comparison with xAFP

The checkout provides JPEGs for all five fillet pages and the first 15 pages
of each other file. These are renderer references, with no printer certification.
The check resizes each reference to the 96 dpi grid using Lanczos, thresholds
grayscale below 192 and measures intersection over union of dark pixels.
Two empty masks score one. Medians include repeated and blank pages.

| File | Pages checked | Image placements | Reference pages | Java / xAFP | Chromium / xAFP | Java / Chromium |
|---|---:|---:|---:|---:|---:|---:|
| fillet.AFP | 5 | 15 | 5 | 0.9496 | 0.9486 | 0.9967 |
| _provini.afp | 136 | 238 | 15 | 0.7971 | 0.7970 | 0.9236 |
| _provini (1).afp | 152 | 112 | 15 | 0.8313 | 0.8381 | 0.9437 |

On fillet page 1 a 148.08 pt rule behind the portrait exposed square line
caps in Java2D. Flat ends recover the intended bounds and raise Java/browser
overlap from 0.8625 to 0.9967 with the updated image sampling.
Sparse scanned forms remain sensitive to fine lines and JPEG resampling.
On _provini page 4 the two image placements are present with no text
orders, yet the respective scores against xAFP are only 0.5820 and 0.5850.
The other 258 pages lack independent pixel references in this checkout.

At the same integer output dimensions the Java check now uses
`renderFitted` to match the SVG viewport. Absolute physical scaling is
still available. On the 152-page input the 15-page Java/reference median
was 0.7664 with the previous renderer, 0.7783 with filtered JPEG reduction
alone and 0.8313 with the fitted viewport. On the 136-page input these
values were 0.7930, 0.8030 and 0.7971. The fit improves agreement with
the browser on both. Across the 35 reference pages, the median Java/browser
score moved from 0.7950 to 0.9406. Chromium/reference scores stayed the
same to four decimal places. The test also resolves local glyph references,
checks separate page ID namespaces and follows XLink references in print SVG.

### Sequential rendering measurements

Use the pinned sources above. For a comparison, save the baseline
`target/classes` and packaged `target/consumer` directories before rebuilding.
Compile the current harness once. Prefix the runtime classpath with the
classes directory under test. The timing branch uses the original fixed
96 dpi transform with both versions. Add psutil to the Python environment.

```sh
mkdir -p target/measurement
javac -proc:none -cp "$AFP_CP" -d target/measurement tools/XafpPages.java
for name in 'fillet.AFP' '_provini.afp' '_provini (1).afp'; do
  java -Xms128m -Xmx512m -cp "target/measurement:$CLASSES:$AFP_CP" \
    XafpPages "$XAFP/src/test/resources/testcases/xafp/$name" --measure
done
python3 tools/teavm/measure_xafp.py "$XAFP/src/test/resources/testcases/xafp" "$CONSUMER"
```

Local comparison with 0e0e6cc on JDK 25.0.5.1. Each JVM renders the entire
input once for warmup and three times for measurement. Medians include
parsing, fresh per-document caches, white page buffers and Java2D painting.
They exclude PNG encoding. Allocation is cumulative on the calling thread.
The five-page input spends extra work on filtering photographs, with
little opportunity to amortize it.

| Input | JVM seconds before / after | Thread allocation MiB before / after |
|---|---:|---:|
| fillet.AFP | 0.127 / 0.273 | 80.68 / 84.25 |
| _provini.afp | 2.008 / 1.743 | 816.32 / 603.32 |
| _provini (1).afp | 1.776 / 1.383 | 1598.85 / 803.95 |

Chromium 138.0.7204.0, one sequential pass per version and a fresh browser
per file. Timings include indexing, page generation, DOM replacement and
outerHTML serialization. They exclude browser startup and do not wait
for every paint. Peak RSS sums Playwright and browser child processes
sampled every 100 ms. Shared memory may be counted multiple times.
The values are local observations and can vary with system load.

| Input | Browser seconds before / after | Peak summed RSS MiB before / after | Serialized characters before / after |
|---|---:|---:|---:|
| fillet.AFP | 0.686 / 0.591 | 566.8 / 553.8 | 2,640,439 / 2,457,453 |
| _provini.afp | 40.414 / 11.257 | 1220.3 / 1224.2 | 144,208,747 / 65,004,221 |
| _provini (1).afp | 139.912 / 23.129 | 1276.3 / 1197.4 | 449,831,565 / 76,159,457 |

The 136-page run shows essentially unchanged process memory despite
the reduction in serialized data. The harness requests one page per
Playwright evaluation. In an exploratory run with two concurrent Chromium
instances and one long JavaScript evaluation per file, both versions
crashed on the 152-page input. The sequential test does not establish
a safe concurrency level.

### Isolated graphics

For fillet.AFP the extractor preserves each original BGR through EGR byte,
the page descriptors and five page boundaries. It omits font resources,
text, images outside GOCA and other non-graphics objects.

The red fill on page 1 overlaps the corresponding full-page xAFP JPEG
color mask with IoU 0.5780. The blue fills on pages 2 and 4 each reach
0.94472. The JPEG contains other content, especially text and an image
over the page 1 wave. There is also a genuine curve difference.
[xAFP FilletOrder](https://github.com/lumpchen/xafp/blob/01c50f7c074a3fe5d99b8c6c0ffefc6adf8c6826/src/main/java/me/lumpchen/xafp/goca/FilletOrder.java)
groups input points in threes for cubic curves. AFPC-0008-03 pp. 26–27
specifies quadrants tangent at adjacent midpoints. The diagnostic derives
ellipses directly from the raw GFLT points and samples each emitted JVM
cubic at 257 parameter values. It checks collinear points separately.
Maximum sampled radial projection differences were 0.000445 pt on page 1
and 0.000732 pt on pages 2 and 4. These are geometric measurements on
selected waves, not full-page pixel accuracy or a printer certification.

## Multi-thousand-page browser checks

The extended suite uses two different workloads. Apache FOP produces
matching AFP and PDF files from a common FO source. The photo-heavy job
uses the original _provini.afp resource group once and repeats the complete
document sequence 16 times. Only the original 136 pages are distinct.
Neither job is a production printer spool with an independent hard copy.

Use the same classpaths, FOP configuration and browser setup as above.

```sh
python3 tools/large_goca.py target/job.fo --pages 2048
for format in afp pdf; do
  java -Xmx768m -cp "$FOP_CP" org.apache.fop.cli.Main \
    -c src/test/resources/interoperability/fop-color.xconf \
    -fo target/job.fo -$format target/job.$format
done
corpus="$XAFP/src/test/resources/testcases/xafp"
python3 tools/teavm/check_large_graphics.py --pages 2048 "$corpus" target/job
python3 tools/teavm/check_long_job.py "$corpus"
python3 tools/teavm/check_xafp.py "$corpus" --shared-photos
python3 tools/teavm/measure_xafp.py "$corpus" target/consumer --shared-photos
```

The long-job check advances the asynchronous iterator one page at a time,
replaces the preceding SVG and compares viewports, counts of paths, uses,
lines and text, and image references with the first cycle. It also checks
random access after the last page. One local Chromium run took 144 s for
2,176 pages. The peak summed child RSS was 984.8 MiB. At 816, 1,632 and
2,176 pages the respective samples were 917.9, 912.3 and 918.5 MiB.
The first 544 pages peaked at 807.9 MiB. This is a measurement of one
workload, with repeated resources and one consumer. It establishes no
general memory ceiling. The initial reference checks overlapped the
beginning of this run in a separate process.

### Shared photo measurements

One sequential pass with 46f8eab followed by one with shared photos enabled,
using the Chromium harness above. The times include serializing live SVG,
which contains temporary URLs in shared mode. The photo data is still held
by the open handle. The standalone print export embeds it again.

| Input | Seconds before / after | Peak summed child RSS MiB before / after |
|---|---:|---:|
| fillet.AFP | 0.754 / 0.548 | 569.0 / 549.6 |
| _provini.afp | 12.224 / 11.506 | 1185.2 / 809.0 |
| _provini (1).afp | 23.072 / 21.823 | 1216.6 / 877.9 |

These local single runs suggest a substantial memory improvement on the
two photo-heavy inputs. The timing differences on those files are small
enough to warrant repeated trials before estimating a throughput gain.
On all 35 reference pages the three ink-overlap scores matched 46f8eab
to four decimal places. The check verifies JPEG embedding in print output
and that the shared object URL becomes unavailable after closing the handle.

The separate 2,048-page FOP job contained 12,288 paths. The Java and
Chromium geometry checks agreed on every page. The largest measured
edge difference from FOP PDF was 0.25 pt. This compares vector bounds
and stroke attributes, not the pixels of a physical printer.

For the concurrent stress check, run the following command twice in
parallel. Each run opens a fresh Chromium instance, processes all 152
pages of _provini (1).afp in one JavaScript evaluation and checks the
page and image totals. This exercises the iterator with shared images.
It does not set a supported concurrency limit.

```sh
python3 tools/teavm/check_long_job.py "$corpus" --batch
```

Both simultaneous instances completed in the local check. Each reported
152 pages, 112 images and 63,239,746 serialized SVG characters.

## Indexed access and tablet profiles

Use the previous setup and the same FO generator without `--dense`.

```sh
python3 tools/large_goca.py target/big.fo --pages 20480
for format in afp pdf; do
  java -Xmx1024m -cp "$FOP_CP" org.apache.fop.cli.Main \
    -c src/test/resources/interoperability/fop-color.xconf \
    -fo target/big.fo -$format target/big.$format
done
python3 tools/teavm/check_large_graphics.py --pages 20480 "$corpus" target/big
python3 tools/teavm/check_seek.py target/consumer target/big.afp 20480 --check-reads
python3 tools/teavm/measure_xafp.py "$corpus" target/consumer --shared-photos --tablet
```

The JVM full-document reader stopped at its default cumulative limit of
one million outline segments. The comparison tool allows up to 128
segments per expected page across this generated job (2,621,440 total).
Production defaults remain unchanged. The browser interprets individual
indexed pages. All 122,880 paths matched across Java and Chromium for the
tested bounds, stroke widths, strokes and fills. FOP PDF bounds differed
by at most 0.25 pt. A separate dense 256-page run checked 153,600 vertices
with a maximum coordinate difference below 0.299 pt.

The seek probe checks two colors and six paths per page after 100 seeded
and boundary jumps and throughout a sequential scan. It replaces the SVG
in the DOM and does not wait for each frame to paint. FileReaderSync calls
exclude the index pass. Omit `--check-reads` for the older package.
Local single runs on a 22,589,516-byte file gave the following results.

| Chromium with iPad Mini profile | 5eea342 | Windowed reads |
|---|---:|---:|
| Index including worker startup (s) | 1.360 | 0.778 |
| Seek median / p95 (ms) | 3.90 / 10.3 | 3.35 / 9.0 |
| Seek calls / bytes | 200 / 110,300 | 99 / 109,197 |
| Scan calls / bytes | 40,960 / 22,589,440 | 88 / 22,652,512 |
| Scan time (s) | 73.419 | 47.462 |
| Peak summed child RSS (MiB) | 669.5 | 611.0 |

The new scan reads slightly more bytes. A window that ends inside a
page can cause a partial reread. Empty reads are suppressed. These are
browser API calls, not physical disk accesses. The timings are indicative
and include browser overhead.

The tablet measurement counts all SVG DOM nodes including whitespace
and sums serialized characters across pages. Only one SVG is displayed
at a time. The 100 ms RSS samples sum Playwright and browser child
processes and may double count shared memory. Chromium emulates viewport
and touch input, without simulating Apple hardware or Safari memory limits.

| File | SVG characters before / after | DOM nodes before / after |
|---|---:|---:|
| fillet.AFP | 240,676 / 213,676 | 2,123 / 1,620 |
| _provini.afp | 26,158,954 / 22,828,497 | 193,906 / 118,723 |
| _provini (1).afp | 63,239,746 / 51,259,712 | 547,280 / 303,979 |

The three ink-mask scores on each of the 35 xAFP reference pages matched
5eea342 to four decimal places. The remaining reference discrepancies
persist. The separate touch check exercised both iPad Mini and iPad Pro
11 landscape profiles in Chromium.

Two local runs per package with shared photos enabled are listed in
execution order within each column. The first baseline overlapped other
correctness checks, so use the second pair for a timing comparison.

| File | Seconds before | Seconds after | Peak MiB before | Peak MiB after |
|---|---:|---:|---:|---:|
| fillet.AFP | 0.741 / 0.795 | 0.575 / 0.542 | 564.0 / 541.9 | 539.6 / 551.1 |
| _provini.afp | 11.521 / 11.435 | 6.844 / 6.494 | 815.4 / 815.3 | 906.6 / 877.3 |
| _provini (1).afp | 23.165 / 21.103 | 14.71 / 13.611 | 897.7 / 920.6 | 926.5 / 897.0 |

Both photo jobs ran faster in both trials. Smaller SVGs did not lead to
a consistent reduction in process memory. Peak RSS increased in both
runs for _provini.afp. The measurements do not isolate retained worker
objects from browser layout, decoded image buffers or garbage collection.

## JPEG placement and xAFP rounding

The two lowest-scoring layouts occur on seven reference pages. The
first contains two JPEG placements per page and the second contains one.
Neither has text marks. The pinned [xAFP IncludeObject renderer](https://github.com/lumpchen/xafp/blob/01c50f7c074a3fe5d99b8c6c0ffefc6adf8c6826/src/main/java/me/lumpchen/xafp/IncludeObject.java)
rounds both origin and size to integer points before drawing. For example,
the first layout places an image at (317.4, 84.9) pt. At 240 dpi rounding
to (317, 85) moves the left edge by 1.33 pixels. Thin rules make the
binary ink-mask comparison particularly sensitive to this shift.

Run these checks sequentially with the classpath and corpus above.

```sh
python3 tools/teavm/check_jpeg_placement.py "$corpus"
python3 tools/teavm/check_xafp.py "$corpus" --shared-photos
python3 tools/teavm/measure_xafp.py "$corpus" target/consumer --shared-photos --tablet --retention
```

Each cell reports ink-mask IoU for exact AFP placement followed by
whole-point placement. Both outputs are rendered at 240 dpi. The smaller
sizes use identical Lanczos reduction of both the rendering and reference
before thresholding. These results cannot be compared directly to a
preview rendered at 96 dpi.

| Input and pages | Size | Java nearest | Chromium auto | Chromium pixelated |
|---|---|---:|---:|---:|
| _provini.afp 4, 6, 8, 12, 14 | 1920 × 2400 | 0.5233 / 0.9078 | 0.5324 / 0.7842 | 0.5233 / 0.9071 |
| Same pages | 768 × 960 | 0.5916 / 0.9841 | 0.5971 / 0.8260 | 0.5916 / 0.9820 |
| _provini (1).afp 6, 14 | 1984 × 2806 | 0.5359 / 0.9337 | 0.5398 / 0.8016 | 0.5362 / 0.9330 |
| Same pages | 794 × 1122 | 0.5558 / 0.9795 | 0.5807 / 0.8586 | 0.5564 / 0.9793 |

Rounding improves agreement under all three sampling settings on these
pages. This tests compatibility with one renderer. Keep fractional AFP
coordinates for normal output. There is no independent printer proof
for either job.

### Browser retention check

The retention run replaces the displayed page without serializing its
markup. It samples Chromium DOM counters and main-thread JS heap via
DevTools. It requests garbage collection only after the last page and
again after removing that page and closing the document. These calls
are confined to the test. The browser controls collection in production.

| Document | DOM nodes at last page | After GC with page visible | After close and GC |
|---|---:|---:|---:|
| fillet.AFP | 3,438 | 427 | 151 |
| _provini.afp | 60,321 | 167 | 151 |
| _provini (1).afp | 47,137 | 161 | 151 |

The last page counts vary with collection timing. The common final
count suggests old page trees can be reclaimed. These counters do not
measure worker memory, GPU buffers or decoded JPEG memory. Removing
the Image references while retaining only Blob URLs increased peak
child RSS in one local trial from 871.9 to 987.0 MiB and from 867.3 to
1,149.0 MiB on the two photo jobs. That change was discarded. This
revision makes no claim of reduced viewer RSS.

Overlapping test runs experienced Chromium crashes on the local host.
The two image checks now run the JVM with a 256 MiB heap limit before
launching a fresh browser for each input. All three sequential commands
passed. Default placement retained the previous three scores on all
35 reference pages to four decimal places.

## Mixed stock and external corpus, 27 December 2026

The [stock fixture](../src/test/resources/interoperability/fop-stock.fo)
changes from a 4 × 6 inch label to a 5 × 3 inch card. Apache FOP 2.11
creates separate AFP and PDF files. The [check](../tools/check-stock.sh)
renders AFP with strict resources and compares the frame on each page to
Poppler at 72 dpi, compositing transparent black over white. It checks page
order, exact dimensions, nonempty ink and every thresholded pixel. Both
pages had 1,548 dark pixels and zero differences. This isolates geometry
and buffer resizing. It does not measure color or font fidelity.

Run from the root with Java 25 and Poppler installed.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
mvn -B -f tools/fop-runtime/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -Dmdep.outputFile="$PWD/target/fop.cp"
bash tools/check-stock.sh "$(cat target/fop.cp)" "target/classes:$(cat target/classpath.txt)"
```

The same pinned afplib tree used on 26 December was checked locally against
AFP cdbf2d5. All 12 raw round trips matched the source SHA-256 digests
(238 fields). Strict page reading delivered one page each for start and
ende, with 45 and 37 marks respectively. The empty hello stream yielded
zero pages. Of the nine other inputs without Begin Page fields, five were
rejected at document structure checks, two at overlay name checks, one at
form attributes and one at resource group validation. These inputs include
standalone resources and fragments. Field preservation alone says nothing
about visual fidelity. No upstream files are included.

## External resource and CMYK checks

Local evaluation on 27 December 2026 used the [pinned afplib sources](https://github.com/yan74/afplib/tree/770eec9e745199cee5c69fddfaae595defa9e59f/org.afplib/testdata).
Supply each resource independently to avoid duplicate overlay names.

- C0X00006.afp loads as a standalone font set. See the [Latin font check](#latin-font-check) for actual rendering. The synthetic FocaRasterFontTest compares
  direct and coded mappings with native raster output on both reader paths.
- cs.afp and repeatingGroupVariableLength.afp index with distinct wrapper
  and inner names. Only the latter has no painting objects. Indexing does
  not verify all external references. FormResourcesTest checks placement,
  scope restoration and rejection of mismatched end names.
- bim.afp is an image object. For local testing, insert it unchanged inside
  a single AFP page after the active environment. Its 1422 × 994 presentation
  space contains one 711 × 497 tile at half resolution. The Java raster
  and both Chromium previews (TeaVM JavaScript and Wasm GC) gave the same
  SHA-256 for the row-major RGBA bytes,
  `4f87365b8fa728d3f7a3ee2f2e9a7584552931aacbbec8f97221179f5fcd8453`.
  Independently concatenate each band's FE9C payload after the three-byte
  band header, decode each grayscale JPEG with Pillow, merge in CMYK order
  and convert to RGB. The mean absolute channel difference was 0.02085
  on the 0–255 scale with a maximum of 2. This measures preview consistency,
  not printer color fidelity.

The [IOCA reference](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ioca-reference-07.pdf)
describes Tile Size, IDE Structure and Band Image Data. The original single-tile
fixture uses an empty TOC, zero offset, explicit relative resolution 1 or 2,
full coverage, four ordered eight-bit bands and additive component values.
An empty band represents zero ink. Limits include one million pixels per
tile and one million encoded bytes per band, plus the image and job budgets.
The preview approximates each output channel by multiplying the complements
of the corresponding ink and black. The [MO:DCA mapping](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf)
for position and trim is accepted only when the physical dimensions match
exactly. CmykTileTest uses generated images and checks malformed input.

## Tile assembly and color checks

The extended IOCA reader supports four ordered grayscale JPEG bands per
tile. An empty table requires top-down, left-to-right tile order. A populated
table permits reordered tiles. Entries must be sorted by origin and identify
the correct Begin Tile offset in the logical segment, independent of IPD
boundaries. Each entry must match the position, size, resolution and JPEG
encoding of the corresponding tile. See the Tile Position, Tile Size and
Tile TOC sections of the [IOCA reference](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ioca-reference-07.pdf).

The current subset requires a uniformly aligned grid at relative resolution
1 or 2. Uncovered pixels, overlapping rectangles, mixed resolutions and
more than 4,096 tiles fail. The assembled raster consumes the document pixel
budget once. Compressed byte limits apply across all tiles. Only the current
tile retains JPEG bands. The full output raster and coverage bitmap are
allocated during assembly.

Local checks on 27 December 2026 used a 32 × 24 image with four rectangles,
two different row splits, 71-byte IPD chunks and both sequential and reversed
indexed streams. The three portable preview paths produced identical RGBA
bytes for the reversed stream. The Java ICC path used the local Ghostscript
default_cmyk.icc profile (SHA-256
`8472fa1493a024b800b67dee9424835ec0c41ab79490200ae8ec4a689fd1b9a9`).
All four test colors matched Pillow ImageCms using relative colorimetric
conversion to sRGB. For the external bim.afp example the mean absolute RGB
channel difference was 0.744 and the maximum was 5 on a 0–255 scale.
Different JPEG decoders and sRGB profiles can affect this end-to-end comparison.
The same input profile may be supplied with `-Dafp.test.cmyk=/path/to/profile.icc`
for the local JUnit check. No profile is distributed.

## Latin font check

The sample C0X00006.afp identifies itself as CZH200, Helvetica Latin 1.
The [IBM font summary](https://www.ibm.com/support/pages/system/files/support/nas/nastech.nsf/0/d955976bc64fa91285257bc1005d3381/%24FILE/IBM%20AFP%20Font%20Collection%20for%20i%20Font%20Summary%20%28G544-5846-03%29.pdf)
identifies the character set. It does not establish a unique original job encoding.
For the [local check](../tools/VerifyLatinFont.java), obtain the IBM registry
tables for [273](https://public.dhe.ibm.com/software/globalization/gcoc/attachments/CP00273.pdf)
and [500](https://public.dhe.ibm.com/software/globalization/gcoc/attachments/CP00500.pdf).
Use one text file per table with 191 rows. Each row contains an uppercase
two-digit hex byte, one space and the eight-character graphic identifier.
Use the column as the high nibble and the row as the low nibble.

```sh
mvn compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" tools/VerifyLatinFont.java C0X00006.afp 00273.txt 00500.txt
```

The check constructs temporary FOCA envelopes in memory, selects a 12-point
outline and renders each repertoire in identifier order plus a text sample
including German umlauts and sharp S. All 191 identifiers resolved in both
mappings. The SVG results matched byte for byte. Deliberately interpreting
German bytes with the international mapping changed the output. These are
registry-based test mappings. The original job's code page file and usage
flags were unavailable. The font and registry tables stay outside the repository.
