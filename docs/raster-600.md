# Raster export verification at 600 dpi

[Documentation](README.md) · [Browser raster API](browser-rendering.md#raster-output) · [Memory accounting](document-jobs.md#memory-accounting)

Use [bounded RGBA delivery](#bounded-rgba-delivery) for the strip memory
measurements and [dual-runtime verification](#december-2026-dual-runtime-verification)
for JavaScript and WebAssembly comparisons. The earlier baseline below
predates AFP's Wasm worker. Compare only rows measured with the same
input, pixel dimensions, strip size and timing boundaries.

## Earlier JavaScript-only AFP baseline

The test used JDK 25 with a 64 MiB heap and two active processors, plus
headless Chromium. Output strips contained 128 rows. Each process wrote
PNG first and an image-only PDF next. The PNG and decompressed PDF image
matched byte for byte for all 13 pairs. In this baseline, JavaScript and Wasm were separate
JavaPostScript builds. AFP used a dedicated JavaScript worker.

| Input | Engine | PNG ms | PDF ms | Peak RSS MiB | Peak PSS MiB | Peak USS MiB |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| fillet.AFP | Java | 924 | 642 | 130.3 | 118.0 | 107.0 |
| fillet.AFP | Chromium | 3314 | 2942 | 561.3 | 375.7 | 297.5 |
| EPS fixture | Java | 634 | 397 | 68.8 | 53.0 | 45.4 |
| Same EPS | Chromium JS | 1362 | 1226 | 365.2 | 183.5 | 106.1 |
| Same EPS | Chromium Wasm | 484 | 336 | 366.9 | 185.5 | 109.2 |

AFP figures are medians over five different pages at 5100 × 6600. The EPS
is the first corpus entry, 5675 × 2842, origin (0,0), SHA-256
`ba486060c08a896181159d61d999f2ce29fdf6cccfe186de96ca4f81343c7d33`.
EPS figures are single cold observations. Java parsed the files before
timing (518 ms AFP and 53 ms EPS). Browser PNG includes first page
interpretation, PDF reuses it. Browser timings include Blob assembly,
exclude subsequent transfer to the verifier, and start after loading.
Java times include writing the output files. No speedup is inferred.

Use tools/Export600.java with the joint test classpath. For AFP pass the
input name and output prefix. For EPS append pixel width and height. For
example, after compiling the tool run the following with the appropriate
classpath and local source.

```sh
python tools/measure_process.py -- java -Xmx64m -XX:ActiveProcessorCount=2 -cp "$CP" Export600 fillet.AFP /tmp/afp
```

Linux psutil sampled the Java process or the Chromium browser process and
all descendants with 25 ms between samples. For Playwright, wrap the test
in ProcessPeaks with the browser PID, excluding the Python verifier.
Each column reports its own maximum sum over live processes. RSS counts
shared pages multiple times. PSS apportions them and USS counts private
pages. Short peaks between samples may be missed. These are export runs
on selected inputs, separate from the full quality sweep.

## Image checks

For fillet.AFP the mean absolute RGB difference on the 0–255 scale at
600 dpi was approximately 0.325 in both engines against MuPDF rendering
the JVM vector PDF. The largest page mean difference between Java and
Chromium was below 0.000005. The same AFP interpreter produced the
reference PDF. Independent printer equivalence remains unverified.
The EPS output was identical across the three builds, with a mean
absolute RGB difference of 0.0416 against the stored Ghostscript result.

The previous 600 × 800 pixel check isolates minification. A bounded box
filter replaces nearest-neighbor sampling on minified axis-aligned JPEG
images. The direct renderer now handles fractional rectangular clips
as sample bounds, avoiding repeated full-strip masks. The interpreter
retains a single resolved page in each browser worker.

| Input | Pages | Previous RGB MAE | New RGB MAE |
| --- | ---: | ---: | ---: |
| fillet.AFP | 5 | 1.380 | 1.078 |
| _provini (1).afp | 152 | 1.232 | 1.078 |
| _provini.afp | 136 | 2.237 | 1.578 |

All 293 preview pages ran directly. The 23 blank pages matched the
PDF references. Run tools/teavm/check_raster_corpus.py with --pdf-dir
to reproduce the preview comparison. The first-page PostScript sweep
is described in the companion JavaPostScript document-core guide.

## December 2026 dual-runtime verification

The AFP module worker now reports the selected runtime. The default tries
TeaVM Wasm GC before falling back to JavaScript. For benchmarks specify
the runtime explicitly. The probe checks the runtime, saves both outputs
and samples the Chromium process tree using psutil on Linux. Use a fresh
destination per command, Playwright and a local Chromium executable.
Run each job separately from the project root after packaging the viewer.

```sh
python tools/measure_browser.py afp wasm target/consumer fillet.AFP 5100 6600 out-afp-wasm
python tools/measure_browser.py ps wasm ../JavaPostScript/target/browser input.eps 5675 2842 out-ps-wasm
```

Repeat with js and new output directories. AFP uses the dimensions in the
document. For EPS use the first fixture above. As before, measure Java
with Export600 and measure_process.py. The RSS sum counts shared pages
multiple times. PSS apportions them and USS includes only private memory.
Each sample is followed by a 25 ms pause, so brief peaks may be missed.
The peak covers both exports, including runtime and retained data.

| Input | Engine | PNG ms | Raster PDF ms | Peak RSS MiB | Peak PSS MiB | Peak USS MiB |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| fillet.AFP | Java | 884.5 | 544.9 | 134.5 | 133.3 | 133.2 |
| fillet.AFP | Chromium JS | 2767.4 | 2687.0 | 550.4 | 374.4 | 296.1 |
| fillet.AFP | Chromium Wasm | 1463.5 | 1349.9 | 524.2 | 340.8 | 263.0 |
| EPS fixture | Java | 424.4 | 156.0 | 70.1 | 68.9 | 68.9 |
| EPS fixture | Chromium JS | 1294.5 | 1308.2 | 364.7 | 184.2 | 107.0 |
| EPS fixture | Chromium Wasm | 315.5 | 284.7 | 366.5 | 184.9 | 107.0 |

Java parsing took 232.5 ms for AFP and 47.4 ms for EPS.
Timings use the same definitions as the earlier baseline. These are five
AFP page medians and a single EPS observation per engine. No reference
images were loaded during these serial exports. Each of the 18 PNG outputs
matched its decoded raster PDF image exactly. JavaScript and Wasm produced
identical RGB on all six pages. For EPS all engines matched one another,
with RGB MAE 0.04162 against Ghostscript on a 0–255 scale. For AFP the mean
page MAE was 0.3250 against MuPDF rendering of the Java vector PDF. This
checks rendering consistency and shares the AFP parser with the test.
Java-to-browser MAE stayed below 0.000005 on each page.

The separate 293-page preview comparison repeated the preceding table
with the Wasm worker. Independent xAFP text-mask IoU was 0.90478 on start
and 0.92558 on ende. Geometry, rules, text runs and Data Matrix payloads
passed the external overlay checks. These are separate from the 600 dpi
export timings and do not establish printer fidelity.

## Expanded 600 dpi export check

Use the same 128-row export strips, memory sampler and input dimensions as
above. Run the jobs serially, with a new JVM or Chromium per document and
engine. The Java tool accepts a third argument for AFP, a comma-separated
list of one-based page numbers. The browser tool takes `--pages 1 68 136`.
For the two long AFP files, pass `-Dbenchmark.outlineSegments=8000000` to
the Java probe. Reading the complete document exceeds the default cumulative
one-million-segment budget. The browser indexes the files and interprets
selected pages. Product defaults are unchanged. Java parsing is timed
separately. Browser PNG includes first rendering, and PDF reuses the page.

| AFP source | Pages | Pixel dimensions |
| --- | --- | --- |
| fillet.AFP | 1–5 | 5100 × 6600 |
| _provini.afp | 1, 68, 136 | 4800 × 6000 |
| _provini (1).afp | 1, 77, 152 | 4960 × 7015 |

For the PostScript exports use zero-based manifest indices 0, 3, 5, 17,
169, 317 and 407. All have zero origin. The export path uses one million
interpreter operations. Compare RGB bytes from the PNG and decompressed
PDF image before comparing to the Ghostscript RGB references. AFP uses
a 600 dpi MuPDF rendering of the Java vector PDF. Limit the comparison
to the export dimensions when floating-point PDF extents produce an extra
edge pixel. This comparison shares the parser. It is not a printer proof.

For side-by-side photographs, a two-entry identity cache reuses decoded
ARGB rasters across bands. It holds up to 24 MiB of sample data and
replaces entries when dimensions change. The browser export path uses the
decoder array directly, releases the temporary JPEG canvas and reuses a
64 KiB output buffer after the worker copies each chunk into a Blob.

| Input group | Engine | Median PNG ms | Median raster PDF ms | Highest process-tree PSS MiB | Mean RGB MAE / 255 levels |
| --- | --- | ---: | ---: | ---: | ---: |
| 11 AFP pages | Java | 578.8 | 439.4 | 139.2 | 0.26708 |
| 11 AFP pages | Chromium JS | 2729.2 | 2628.8 | 307.0 | 0.26683 |
| 11 AFP pages | Chromium Wasm | 975.4 | 891.4 | 361.4 | 0.26683 |
| 7 EPS pages | Java | 115.7 | 121.0 | 66.5 | 0.54155 |
| 7 EPS pages | Chromium JS | 427.3 | 275.8 | 186.0 | 0.54155 |
| 7 EPS pages | Chromium Wasm | 98.3 | 61.7 | 189.6 | 0.54155 |

All 54 PNG and raster PDF pairs contained identical RGB data. Both browser
runtimes agreed pixel for pixel on all 18 pages. The Java output matched
exactly on EPS and differed by at most 0.00804 mean levels per AFP page.
On fillet.AFP alone the JS and Wasm PSS peaks fell from 374.4 and 340.8
to 304.0 and 322.0 MiB. On EPS index 0 the same peaks rose from 184.2
and 184.9 to 185.6 and 189.6 MiB. These are single runs. In paired local
Java checks, PNG time for pages 68 and 136 of _provini.afp dropped from
9464/9732 ms to 987/716 ms with the second JPEG slot. The encoded files
were byte-identical across those checks.

## Bounded RGBA delivery

The worker fills the final transferable typed array from synchronous
RGBA strings with at most 16,384 pixels each. The shared BandReader uses
at most 64 KiB of Java scratch bytes for streaming. Full pixel and clip
buffers still scale with band dimensions. Existing AFP consumer APIs
continue to return ImageData. The contiguous Java read method remains
available for consumers requiring a single string.

Run the browser probe with `--bands --pages 1 --rows 512` for the
first page of fillet.AFP and the zero-origin EPS at manifest index 0.
The new directory contains per-strip SHA-256 values for checking data
identity. Timing includes rasterization, delivery and construction of the
typed arrays. It excludes the hash and HTTP transfer. Memory covers the
entire Chromium process tree including verification. The PS fixture uses
the default interpreter resources. Its graphics coverage changes between
versions, so compare hashes across JS and Wasm at the same revision.

### Measurements on 2026-12-26

Single fresh Chromium runs at 600 dpi, 512 rows. Baselines are AFP
868d58c8 and JavaPostScript e7344aa0. Each pair is baseline → streamed.
The figures include the browser process tree and are workload-specific.

| Input | Runtime | Peak PSS MiB | Render and copy ms |
| --- | --- | ---: | ---: |
| fillet.AFP | JS | 405.3 → 312.2 | 2552 → 2545 |
| fillet.AFP | Wasm | 331.8 → 361.1 | 1390 → 1859 |
| EPS index 0 | JS | 405.3 → 220.1 | 2133 → 1582 |
| EPS index 0 | Wasm | 337.8 → 227.6 | 1191 → 1082 |

Strip hashes matched across runtimes in all four comparisons and
between revisions for AFP. AFP Wasm regressed at 512 rows despite
the reduced size of individual transfers.

Repeating fillet.AFP with 128 rows reduced absolute Wasm memory, but
did not reverse its regression. Wasm took 1559 → 1685 ms at 304.1 →
337.8 MiB peak PSS. JS took 2107 → 2055 ms at 349.7 → 322.7 MiB.
These single observations do not justify changing the default row count.

### Packed browser delivery

The worker now passes an exact-sized Uint32Array over its final RGBA
buffer to TeaVM. BandReader.packed emits eight opaque pixels at a time
and reports the valid length of the last group. The adapter accounts
for native byte order. The worker transfers the backing buffer after
the render, without creating an intermediate binary string.

Only the next consecutive strip of the same dimensions on the same
prepared page can reuse the scratch raster. The cache is invalidated on
a new document, page change, changed geometry or failed replay. A shorter
final strip gets a separate text painter. The browser test alternates
pages 1, 2 and 1 at 201 × 101 pixels to exercise the final partial group
and the partial strip in both runtimes.

The five pages of xAFP fillet.AFP were also checked at 5100 × 6600,
512 rows at a time. All 65 SHA-256 strip hashes matched between JS,
Wasm and the Wasm build at 2e1b94dc. This checks preservation of the
previous pixels, independently of any printer reference.

#### Serial Chromium measurements after buffer reuse

The same page of fillet.AFP was measured in fresh browsers using
--bands --pages 1 and either 512 or 128 rows. For each Wasm strip
height, builds ran in order A, B, C, C, B, A. A denotes 868d58c8
before the initial regression, B denotes 2e1b94dc, C denotes packed
transfer with sequential reuse. The table shows the larger sampled
process-tree PSS peak and mean render plus transfer time of the two
runs. JS was measured once per build. All hashes matched within each
strip height. Timing excludes hashing and transport to the HTTP sink.

| Engine and rows | A MiB | B MiB | C MiB | A ms | B ms | C ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Wasm 512 | 337.5 | 344.6 | 328.0 | 1655 | 1704 | 941 |
| Wasm 128 | 312.9 | 339.5 | 287.9 | 1594 | 1801 | 780 |
| JS 512 | — | 333.3 | 311.9 | — | 2265 | 944 |

Both Wasm peaks were below the pre-regression baseline on this fixture.
The test does not impose a universal memory bound on AFP jobs.

### Integration with JavaPostScript PR 217

The rectangle and wide-span paths now live in document-core ScanConverter.
Both use the same quarter-pixel sample centres as the general scan. Masks,
partial vertical clip rows and sampled strokes retain the general path.
The desktop adapter continues to account for image offset, stride and
opaque RGB storage. PR 217 compares the optimized shapes against equivalent
five-vertex contours.

After integration, the JS and Wasm workers reproduced all 65 strip hashes
for the five pages of fillet.AFP at 5100 × 6600 with 512-row strips against
the prior Wasm build at ce2519df. This test checks pixel stability.
The [PostScript corpus](https://github.com/carstenartur/JavaPostScript/blob/dffff8784bab47ddb4932bb413bcef9367926d11/docs/document-core.md)
measures a different input format and does not establish AFP conformance.
