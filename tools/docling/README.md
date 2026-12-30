# Convert AFP pages to a Docling document

[Project home](../../README.md) · [Documentation](../../docs/README.md) · [Comparison with an external file](../../docs/rafptor-comparison.md#interpreting-the-three-pdfs)

This optional adapter uses the existing Java page reader and the
[DoclingDocument API](https://docling-project.github.io/docling/reference/docling_document/).
The adapter runs locally with JDK 25, Maven and Python 3.12. The original
text and region export was also tested on Python 3.14. All files in this directory
are covered by the [project MIT license](../../LICENSE). The separately
installed [docling-core 2.110.0](https://pypi.org/project/docling-core/2.110.0/)
is MIT licensed. [Pillow](https://pypi.org/project/pillow/) checks embedded
images. All dependencies retain their respective licenses. The tests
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

## Choose the extraction mode

By default, the JSON retains display-list order, one item per text run and
one region per picture. Use that mode to inspect the source before applying
layout heuristics. The following example suits a single-column invoice with
individually positioned amounts and a company logo.

```sh
python tools/docling/afp_docling.py invoice.afp invoice.json --charset IBM500 \
  --reading-order rows --detect-tables --embed-images
```

| CLI option | Python keyword | Behavior |
| --- | --- | --- |
| `--reading-order source` | `reading_order="source"` | Follow the producer’s drawing order. This is the default. |
| `--reading-order rows` | `reading_order="rows"` | Read top to bottom and sort upright text on each line from left to right. |
| `--reading-order columns` | `reading_order="columns"` | Read the left column first when a clear gutter separates two columns. Fall back to row order. |
| `--detect-tables` | `detect_tables=True` | Turn aligned grids of text into Docling tables with a bounding box per cell. |
| `--embed-images` | `embed_images=True` | Store PNG or JPEG pixels in the JSON so the reader needs no external files. |
| `--metadata` | `metadata=True` | Include decoded logical tags and index attributes in the document body’s metadata. |
| `--nop-profile FILE` | `nop_profile=Path("ops.properties")` | Also include matching NOP attributes. Requires metadata extraction. |

For a two-column article, start with `--reading-order columns` alone.
Table detection runs first when both options are enabled. Aligned lines in
parallel columns can resemble table rows.

## Extract selected metadata

The default conversion leaves private attributes out of the result. Add
`--metadata` to include decoded TLE and IEL records. To extract proprietary
values as well, specify a local [NOP profile](../../docs/nop-profiles.md).

```sh
python tools/docling/afp_docling.py invoice.afp private.json --charset IBM500 \
  --metadata --nop-profile ops.properties
```

In Python, access the same ordered list through Docling’s custom metadata
namespace. A document without matching records has no AFP metadata field.

```python
from pathlib import Path
from afp_docling import convert, export_page_markdown

doc = convert(Path("invoice.afp"), charset="IBM500", metadata=True,
              nop_profile=Path("ops.properties"))
page_markdown = export_page_markdown(doc)
attributes = getattr(doc.body.meta, "afp__metadata", [])
group_tags = [a for a in attributes if a["source"] == "TLE" and a["groups"] and not a["page"]]
```

**Before sharing Markdown**, use `export_page_markdown(doc)`. Docling's
default Markdown export can include custom metadata, even after reloading
a JSON file. The helper uses Docling's [metadata filter](https://docling-project.github.io/docling/reference/docling_document/)
to omit `afp__metadata` from Markdown while retaining it in the document.
The filter leaves visible page text and unrelated annotations intact.

Each object records the source type, name, value, profile, byte offset,
field ordinal and document, group, page and index scope. The array preserves
repeated names and stores [group tags](../../docs/metadata-tags.md) once at
their source. Missing values are null. Index offsets and extents use decimal
strings. Metadata adds no text, tables or visible page marks.

The bridge makes a separate streaming pass over the same seekable input.
Undecoded fields and unmatched NOPs stay out of JSON. Limits are 10,000
attributes and 4 MiB total UTF-8 bytes for the individual JSON objects.
Exceeding either limit fails conversion before the CLI creates the output.
Attributes may include identifying information absent from the printed page.
Check the profile, trusted inputs and permissions before sharing the JSON.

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

To inspect detected tables and pictures, use the same options as in the
invoice example. Docling stores each detected cell once in the table.
Use `doc.body.children` for the order across item types.

```python
doc = convert(Path("invoice.afp"), charset="IBM500", reading_order="rows",
              detect_tables=True, embed_images=True)
for table in doc.tables:
    for row in table.data.grid:
        print([cell.text for cell in row])
for picture in doc.pictures:
    print(picture.image.mimetype, picture.image.pil_image.size)
```

## Interpretation and limits

- Each AFP page, including a blank one, becomes a one-based Docling page.
  Text spans count Unicode code points within the run. Coordinates are in
  points from the top left. Run boxes use estimates of 0.6 em per character,
  0.8 em ascent and 0.2 em descent. All four corners are transformed before
  computing the axis-aligned box.
- Row grouping tolerates center offsets of up to 35% of the smaller run
  height. Column detection looks for a gap wider than two median run heights
  between vertically overlapping groups with at least two runs on each side.
  A heading crossing the gap starts a new section. Rotated text and pictures
  are placed by their boxes and excluded from column and table inference.
- Tables need at least two adjacent rows of two or more separated, upright
  runs. Each row must have the same number of cells. Each column must share
  a left or right edge within 35% of the first row’s median run height.
  With source order, the table replaces its earliest member in the stream.
  Irregular rows stay as text unless they independently form a smaller grid.
  Check the result for split runs, merged cells, empty cells and multiline
  values. No headers, paragraphs or cross-page continuations are inferred.
- Embedded pictures preserve the native pixels before placement, clipping
  or occlusion. Raster marks become PNG with alpha. JPEG marks retain their
  encoded bytes and may include metadata. DPI is estimated from the placed
  horizontal extent. Raster glyphs can appear as pictures. Vector paths,
  lines and outlined glyphs supply no text. There is no OCR.
- The Java reader streams records through a private pipe. Layout analysis
  buffers a page at a time. Python holds the full Docling document and the
  CLI serializes the whole JSON in memory. Embedding large or repeated
  pictures can increase memory use and reveal hidden content. Use trusted
  inputs, protect the JSON and check that you may share the extracted data.
