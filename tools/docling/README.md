# Local AFP to Docling prototype

[Project home](../../README.md) · [Documentation](../../docs/README.md) · [Comparison with an external file](../../docs/rafptor-comparison.md#interpreting-the-three-pdfs)

This optional adapter uses the existing Java page reader and the
[DoclingDocument API](https://docling-project.github.io/docling/reference/docling_document/).
Tested with JDK 25, Maven and Python 3.14. All files in this directory
are covered by the [project MIT license](../../LICENSE). The separately
installed [docling-core 2.110.0](https://pypi.org/project/docling-core/2.110.0/)
is MIT licensed. Its dependencies retain their respective licenses. The tests
generate their own AFP data. No model weights, sample files or external source
code are bundled.

## Convert an AFP file

From the repository root on Linux or macOS run

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
python3 -m venv target/docling-venv
. target/docling-venv/bin/activate
python -m pip install -r tools/docling/requirements.txt
python -m unittest discover -s tools/docling -v
python tools/docling/afp_docling.py input.afp output.json --charset IBM500
```

Choose the Java charset matching the initial font in your input. The example
uses IBM500 with a 10 pt monospaced fallback. Explicit font selections require
resolvable resources. Supply known encodings for named fonts with a separate
`--font NAME=CHARSET` for each one. An example with synthetic names follows.

```sh
python tools/docling/afp_docling.py named.afp named.json --charset IBM500 --font TESTCJK=Big5 --font TESTLAT=ISO-8859-1
```

Names match the case-sensitive AFP coded font name or `CHARACTERSET/CODEPAGE`
key. These bindings supply a 10 pt logical font for decoding. They do not load
glyph metrics or override inline resources. The adapter makes no encoding
guesses. Confirm code pages against the source system before using the output.

The adapter passes the reader's failures through, including a nonzero Java
exit after earlier successful pages. The
CLI opens its output only after conversion and refuses to replace a file.
The corrupt-input test deliberately prints the Java parser error to stderr.

## Use the Python API

To use the result in Python, add this directory to the import path and call

```python
from pathlib import Path
from afp_docling import convert

doc = convert(Path("named.afp"), charset="IBM500",
              named_charsets={"TESTCJK": "Big5", "TESTLAT": "ISO-8859-1"})
for run in doc.texts:
    print(run.prov[0].page_no, run.prov[0].bbox, run.text)
```

## Interpretation and limits

- Each AFP page, including a blank one, becomes a one-based Docling page.
  Text and picture items follow display-list order. No paragraph grouping,
  table detection or reading-order inference is performed.
- Coordinates are in points from the top left. Text spans count Unicode code
  points within the run. Run boxes are estimates using 0.6 em per character,
  0.8 em ascent and 0.2 em descent. All four corners are transformed before
  computing the axis-aligned box. Clipping and occlusion are ignored.
- Image and JPEG marks become picture regions without embedded pixels.
  Vector paths, lines and characters painted as outlines provide no text.
  Raster glyphs can appear as pictures. Check the original before relying on
  extraction, particularly for scanned pages and overlays.
- Java emits page and mark records on a private pipe. Python holds the full
  DoclingDocument and the CLI serializes the whole JSON in memory. Use local,
  trusted documents that fit available memory. No conversion service is
  contacted. Keep exported text and coordinates private when required.
