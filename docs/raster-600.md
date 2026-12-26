# Raster export verification at 600 dpi

The test used JDK 25 with a 64 MiB heap and two active processors, plus
headless Chromium. Output strips contained 128 rows. Each process wrote
PNG first and an image-only PDF next. The PNG and decompressed PDF image
matched byte for byte for all 13 pairs. JavaScript and Wasm are separate
JavaPostScript builds. AFP runs a dedicated JavaScript worker.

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
