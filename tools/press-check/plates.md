# Verify all four CMYK plates

[Press export](../../docs/production-pdf.md) · [File checks](README.md) · [pdf0](pdf0/README.md)

A preview can hide lost ink. For example, the old round trip through RGB
changed C/M/Y/K 255/64/128/255 to 0/0/0/255 with the synthetic test profile.
Both previews were black. This regression compares channel bytes directly and
can also compare all four rasterized plates.

## Reproduce the local check

Use JDK 25, Python 3.12 with pypdf 6.21.4 and Pillow, and optionally a local
Ghostscript command with the tiffsep device. These tools run separately.
No test file, font, third-party program or printing profile is packaged with AFP.
Keep the inputs and generated PDFs private. Confirm you have the rights to
use the files and embed the profile.

1. Supply the standalone afplib image object `bim.afp` identified in the
   [comparison manifest](../compatibility/rafptor.tsv) and the
   `FOGRA39L_coated.icc` file from the TeX Live colorprofiles package.
   Set `AFP_TEST_BIM` and `FOGRA39L` to their paths. [plates.py](plates.py)
   checks both sizes and SHA-256 identities. It downloads nothing.
2. Run the following in the project root. Choose a fresh output directory.
   Leave off `--tiffsep` to compare only the stored samples. The last two
   commands assume the [pdf0 runner](pdf0/README.md) has been built.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
p=target/plate-proof
python3 tools/press-check/plates.py --tiffsep "$AFP_TEST_BIM" "$FOGRA39L" "$p"
python3 tools/press-check/preflight.py "$p"/x4*.pdf
python3 tools/press-check/preflight.py --require-vt "$p"/vt1*.pdf
python3 tools/press-check/mutations.py "$p/x4.pdf" "$p/vt1.pdf"
target/afp-pdf0 x4 "$p"/x4*.pdf
target/afp-pdf0 vt1 "$p"/vt1*.pdf
```

The Python driver splits the 11 band fragments without the AFP reader.
[PlateProof](PlateProof.java) decodes the four grayscale JPEG planes with
the same inverse transform as the reader, compares them with the assembled
image and writes four single-page jobs. The AFP input is a standalone image,
so the test supplies a one-record boundary for PDF/VT-1. Python independently
extracts the image stream, checks its color space, coverage and output intent
and compares every component. A mismatched sample stops the test at the
first channel and coordinate.

The optional RIP step runs Ghostscript at 72 dpi with one source sample per
point and `-dUsePDFX3Profile`. It inverts the grayscale TIFF values to obtain
ink coverage and requires exact equality. This round trip is specific to the
unscaled opaque fixture. Scaling or blending can change rasterized pixels
even if all original operands are present.

## Results on 2026-12-30

Each image contains 711 × 497 pixels and 1,413,468 component samples. The
baseline used the previous writer on main at `e873bd7` with the same FOGRA39L
output profile. For each file the counts compare the decoded source with the
uncompressed PDF image. The final column compares the source with Ghostscript
10.05.1 output. Each row represents one file.

| Export | Source ICC | Changed before | Changed after | Differences across four plates |
| --- | --- | ---: | ---: | ---: |
| PDF/X-4 | Device values | 1,237,946 | 0 | 0 |
| PDF/X-4 | FOGRA39L | 1,167,855 | 0 | 0 |
| PDF/VT-1 | Device values | 1,237,946 | 0 | 0 |
| PDF/VT-1 | FOGRA39L | 1,167,855 | 0 | 0 |

All four decoded PDF streams shared the CMYK SHA-256
`07f176852e57eeb24e31115287936219d68ed57e6be61230caab0bb331247edb`.
An independent decode with Pillow 13.0.0 and libjpeg-turbo 3.2.0 agreed on
1,397,283 samples. The other 16,185 differed by one 8-bit level. This small
decoder difference exists before PDF export. Byte equality is asserted
from the AFP decoder onward.

Both independent file checks returned no findings on the four PDFs and the
image-only pair exposed all 51 injected errors. A separate export from the
1,000-page `meer.afp` gallery job passed both checks with ten recipient
records. See the [coverage limits](README.md#limits) before interpreting a
pass. These tests establish sample preservation for this fixture. They cannot
certify ISO conformity, the producer's original printing condition or a
physical press.
