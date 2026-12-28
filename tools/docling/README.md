# Local AFP to Docling prototype

This optional adapter uses the existing Java page reader and the
[DoclingDocument API](https://docling-project.github.io/docling/reference/docling_document/).
It needs JDK 25, Maven and Python 3.11 or 3.12. All files in this directory
are covered by the [project MIT license](../../LICENSE). The separately
installed [docling-core 2.110.0](https://pypi.org/project/docling-core/2.110.0/)
is MIT licensed. Its dependencies retain their respective licenses. The tests
generate their own AFP data. No model weights, sample files or external source
code are bundled.

From the repository root on Linux or macOS run

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
python3 -m venv target/docling-venv
. target/docling-venv/bin/activate
python -m pip install -r tools/docling/requirements.txt
python -m unittest discover -s tools/docling -v
python tools/docling/afp_docling.py input.afp output.json --charset IBM500
```

Choose the Java charset matching the initial font in your input. The example
uses IBM500 with a 10 pt monospaced fallback. Explicit font selections still
require resolvable AFP resources. The adapter passes the reader's failures
through, including a nonzero Java exit after earlier successful pages. The
CLI opens its output only after conversion and refuses to replace a file.
The corrupt-input test deliberately prints the Java parser error to stderr.

To use the result in Python, add this directory to the import path and call

```python
from pathlib import Path
from afp_docling import convert

doc = convert(Path("input.afp"), charset="IBM500")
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
