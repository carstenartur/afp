# Visual fidelity of AFP images and graphics

[Documentation](README.md) · [External AFP corpus](external-afp-corpus.md) · [Rafptor comparison](rafptor-comparison.md)

Two different checks help isolate a visual difference. The first compares
complete pages across two output formats. The second isolates decoding by
comparing native pixels with the samples stored in external AFP resources.

## Compare complete pages

The [FOP workflow](../.github/workflows/fop-interoperability.yml) runs the same
checks as the local build. The [comparison script](../tools/compatibility/check-visual.sh) creates three AFP
jobs and three companion PDFs with Apache FOP 2.11. The strict AFP reader
renders each job through Java2D. Poppler renders the corresponding PDF at
the same 72 dpi. The two paths share the layout engine and the original
artwork. The PDF path is independent of the AFP parser and rasterizer.

| Test on Linux, JDK 25, Poppler 26.05.0 | Foreground union, pixels | Foreground overlap | Mean absolute channel error |
| --- | ---: | ---: | ---: |
| [Portrait card](../tools/compatibility/card.fo) with a rule frame and three sizes of one RGB image | 22,377 | 97.98% | 5.97 |
| [Landscape chart](../tools/compatibility/chart.fo) with overlapping vector shapes, a line and a hollow marker | 18,232 | 95.88% | 8.61 |
| Card with one stretched image, full page | 25,095 | 85.74% | 25.81 |
| Same diagnostic outside the lower-left image area | 20,342 | 98.22% | 5.42 |

The [comparator](../tools/compatibility/VisualCheck.java) composites AFP
transparency over white. A pixel belongs to the foreground if any of its
RGB channels is below 230. Overlap is the intersection divided by the union
of the two foreground masks. Error is the mean absolute difference over
all three channels on that union, on a scale of 0 to 255. No page is
translated, rescaled or registered after rendering.

Both regular jobs must have one page of the expected size, match selected
colours exactly, exceed 15,000 foreground union pixels, reach 94% overlap
and stay at or below 11 mean channel error. A local negative control
swapping the red and blue channels in the card reference failed a colour
probe. The limits allow for edge rasterization differences. They apply
to these layouts at 72 dpi. Neither job contains text, so this test cannot
establish font fidelity, code page selection or printer output.

### Why the stretched image differs

The diagnostic changes the lower-left image from 54 × 36 pt to 48 × 96 pt
and requests non-uniform scaling. FOP's PDF fills this rectangle. The AFP
Include Object field instead carries mapping triplet `03 04 20`. Under
[MO:DCA Reference, Mapping Option, p. 360](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf#page=392),
this option preserves the aspect ratio and centres the content. The
72 × 48 pixel image therefore occupies 48 × 32 pt, leaving 32 pt above
and below. Changing the AFP reader to stretch this image would violate
the encoded mapping.

The full-page diagnostic score is reported separately. The test checks
the edges of **both** lower-left images within one pixel and still checks
the colour probes. The regular overlap and error limits apply outside
the rectangle from (30, 145) inclusive to (100, 256) exclusive. The
unaltered card exercises the whole page with those limits.

### Run locally

Use JDK 25, Maven, Bash, Python 3 with Pillow and Poppler's `pdftoppm`.
Run from the root of the repository.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
mvn -B -f tools/fop-runtime/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -Dmdep.outputFile="$PWD/target/fop.cp"
cp="target/classes:$(cat target/classpath.txt)"
bash tools/compatibility/check-visual.sh "$(cat target/fop.cp)" "$cp"
```

The check uses original layouts and the project's [generated RGB pattern](../src/test/resources/interoperability/generate-reference-pattern.py).
It removes the temporary AFP, PDF and PNG files on exit. No external
sample download is needed for these page comparisons.

## Check native pixels in external resources

The [offline corpus check](../tools/compatibility/CheckCorpus.java) now
compares every decoded pixel in six SHA-256-pinned Apache FOP files.
A separate unpacker concatenates image fields, reads the raw image data
parameters across field boundaries and expands the uncompressed samples.
It shares the structured field reader with the decoder. It does not use
the production IOCA parameter reader or pixel codecs for its expected values.

| External inputs | Pixels checked | Differences |
| --- | ---: | ---: |
| Two 221 × 96 grayscale images, one byte per sample | 42,432 | 0 |
| Four 608 × 200 bilevel images, most significant bit first | 486,400 | 0 |
| **Six FOP resources** | **528,832** | **0** |

Several files wrap the same artwork differently. The counts include each
wrapper. Invalid placement, a missing resource-group terminator and a
mismatched segment name still fail the separate structural checks as
expected. Correct pixel data cannot establish that the resource can be
placed on a page. The earlier explicit recovery test on afplib's
`IPDSpan` checks another 40,320 pixels separately.

Follow the [source and use decisions](rafptor-comparison.md#source-and-use-decisions)
and [offline setup](rafptor-comparison.md#reproduce-locally) for the 20
authorized inputs. With the classpath above and `AFP_CASES` set to the
external directory, run the following command.

```sh
java -cp "$cp" tools/compatibility/CheckCorpus.java "$AFP_CASES"
```

The local rerun verified all 20 files, 404 fields and three source pages.
Only the measurements and original test code are included here. External
samples and their rendered contents stay outside the repository.
