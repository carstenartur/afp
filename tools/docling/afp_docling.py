# SPDX-License-Identifier: MIT
"""Convert a local AFP file to a DoclingDocument without a PDF or OCR pass."""

import argparse
from base64 import b64decode
from dataclasses import dataclass
from io import BytesIO
import json
from math import isfinite
import os
from pathlib import Path
from statistics import median
import subprocess
from typing import Iterable, Mapping

from docling_core.types.doc.base import BoundingBox, CoordOrigin, Size
from docling_core.types.doc.document import BaseMeta, DoclingDocument, ImageRef, ProvenanceItem, TableCell, TableData
from docling_core.types.doc.labels import DocItemLabel
from PIL import Image


HERE = Path(__file__).resolve().parent
TARGET = HERE.parents[1] / "target"
ORDERS = ("source", "rows", "columns")


def _number(value: str) -> float:
    result = float(value)
    if not isfinite(result):
        raise ValueError("Non-finite AFP coordinate")
    return result


@dataclass(frozen=True, slots=True)
class _Mark:
    index: int
    box: BoundingBox
    text: str | None = None
    upright: bool = False
    image: ImageRef | None = None
    table: TableData | None = None


def _image(dpi: str, payload: str) -> ImageRef:
    resolution = int(dpi)
    if resolution <= 0:
        raise ValueError("Invalid image resolution")
    try:
        # Preserve the encoded bytes, including JPEG quantization and PNG alpha.
        with Image.open(BytesIO(b64decode(payload, validate=True)), formats=("PNG", "JPEG")) as pixels:
            mime = pixels.get_format_mimetype()
            size = Size(width=pixels.width, height=pixels.height)
            pixels.verify()
    except (OSError, SyntaxError) as error:
        raise ValueError("Invalid AFP picture") from error
    return ImageRef(mimetype=mime, dpi=resolution, size=size, uri=f"data:{mime};base64,{payload}")


def _rows(marks: list[_Mark]) -> list[list[_Mark]]:
    """Cluster upright text around the first run's center, avoiding cumulative drift."""
    rows = []
    for mark in sorted((m for m in marks if m.upright), key=lambda m: m.box.t + m.box.b):
        if rows:
            anchor = rows[-1][0].box
            twice_offset = abs((mark.box.t + mark.box.b) - (anchor.t + anchor.b))
            if twice_offset <= 0.7 * min(anchor.height, mark.box.height):
                rows[-1].append(mark)
                continue
        rows.append([mark])
    for row in rows:
        row.sort(key=lambda m: m.box.l)
    rows.extend([m] for m in marks if not m.upright)
    rows.sort(key=lambda row: (min(m.box.t for m in row), row[0].box.l))
    return rows


def _cell_row(row: list[_Mark]) -> bool:
    return (len(row) >= 2 and all(m.upright and m.text.strip() and m.box.height > 0 for m in row)
            and all(b.box.l - a.box.r >= 0.6 * max(a.box.height, b.box.height)
                    for a, b in zip(row, row[1:])))


def _tables(rows: list[list[_Mark]]) -> Iterable[list[_Mark]]:
    """Replace consecutive, complete text grids with one table each."""
    start = 0
    while start < len(rows):
        first = rows[start]
        end = start + 1
        if _cell_row(first):
            height = median(m.box.height for m in first)
            # Each column must keep one consistent edge, e.g. right for amounts.
            left = [True] * len(first)
            right = [True] * len(first)
            while end < len(rows):
                row = rows[end]
                gap = min(m.box.t for m in row) - max(m.box.b for m in rows[end - 1])
                if len(row) != len(first) or not _cell_row(row) or not -0.2 * height <= gap <= 1.5 * height:
                    break
                for i, (a, b) in enumerate(zip(first, row)):
                    left[i] &= abs(a.box.l - b.box.l) <= 0.35 * height
                    right[i] &= abs(a.box.r - b.box.r) <= 0.35 * height
                if not all(l or r for l, r in zip(left, right)):
                    break
                end += 1
        if end == start + 1:
            yield first
        else:
            group = rows[start:end]
            marks = [m for row in group for m in row]
            box = BoundingBox(l=min(m.box.l for m in marks), t=min(m.box.t for m in marks),
                              r=max(m.box.r for m in marks), b=max(m.box.b for m in marks),
                              coord_origin=CoordOrigin.TOPLEFT)
            cells = [TableCell(text=m.text, bbox=m.box,
                               start_row_offset_idx=i, end_row_offset_idx=i + 1,
                               start_col_offset_idx=j, end_col_offset_idx=j + 1)
                     for i, row in enumerate(group) for j, m in enumerate(row)]
            table = TableData(num_rows=len(group), num_cols=len(first), table_cells=cells)
            yield [_Mark(min(m.index for m in marks), box, table=table)]
        start = end


def _columns(marks: list[_Mark]) -> Iterable[_Mark]:
    """Find a persistent two-column gutter. Spanning marks delimit reading bands."""
    boxes = [m.box for m in marks if m.upright]
    if len(boxes) < 4:
        yield from marks
        return
    span = max(b.r for b in boxes) - min(b.l for b in boxes)
    # Ignore possible full-width headings when measuring the gap.
    narrow = sorted((b for b in boxes if b.width <= 0.65 * span), key=lambda b: b.l)
    width = 2 * median(b.height for b in boxes)
    split = None
    edge = float("-inf")
    for i, box in enumerate(narrow):
        gap = box.l - edge
        if 2 <= i <= len(narrow) - 2 and gap > width:
            width, split = gap, edge + gap / 2
        edge = max(edge, box.r)
    if split is None:
        yield from marks
        return
    left = [b for b in narrow if b.r <= split]
    right = [b for b in narrow if b.l >= split]
    if (min(b.t for b in left) >= max(b.b for b in right)
            or min(b.t for b in right) >= max(b.b for b in left)):
        # Two vertically separate indented sections do not make a column pair.
        yield from marks
        return
    pending = []
    for mark in marks:
        if mark.box.l >= split:
            pending.append(mark)
        else:
            if mark.box.r > split:
                yield from pending
                pending.clear()
            yield mark
    yield from pending


def _emit(doc: DoclingDocument, page: int, mark: _Mark) -> None:
    prov = ProvenanceItem(page_no=page, bbox=mark.box, charspan=(0, len(mark.text or "")))
    if mark.table is not None:
        doc.add_table(data=mark.table, prov=prov)
    elif mark.text is not None:
        doc.add_text(label=DocItemLabel.TEXT, text=mark.text, prov=prov)
    else:
        doc.add_picture(prov=prov, image=mark.image)


def _document(name: str, records: Iterable[str], *, reading_order: str = "source",
              detect_tables: bool = False, metadata: bool = False) -> DoclingDocument:
    if reading_order not in ORDERS:
        raise ValueError("Unknown AFP reading order")
    doc = DoclingDocument(name=name)
    page = 0
    marks = []
    attributes = []

    def flush_page():
        if not marks:
            return
        rows = _rows(marks)
        ordered = [m for row in (_tables(rows) if detect_tables else rows) for m in row]
        if reading_order == "source":
            ordered.sort(key=lambda m: m.index)
        for mark in (_columns(ordered) if reading_order == "columns" else ordered):
            _emit(doc, page, mark)
        marks.clear()

    for index, line in enumerate(records):
        text = image = None
        upright = False
        match line.split():
            case ["M", payload] if metadata and not page:
                item = json.loads(b64decode(payload, validate=True).decode("utf-8"))
                if (not isinstance(item, dict) or item.get("source") not in ("TLE", "IEL", "NOP")
                        or not isinstance(item.get("name"), str)):
                    raise ValueError("Invalid AFP metadata record")
                attributes.append(item)
                continue
            case ["P", width, height]:
                flush_page()
                w, h = _number(width), _number(height)
                if min(w, h) <= 0:
                    raise ValueError("Invalid AFP page size")
                page += 1
                doc.add_page(page_no=page, size=Size(width=w, height=h))
                continue
            case [("T" | "R") as kind, l, t, r, b, payload] if page:
                text = b64decode(payload, validate=True).decode("utf-8")
                upright = kind == "T"
            case ["I", l, t, r, b] if page:
                pass
            case ["I", l, t, r, b, dpi, payload] if page:
                image = _image(dpi, payload)
            case _:
                raise ValueError("Invalid AFP bridge record")

        left, top, right, bottom = map(_number, (l, t, r, b))
        if left > right or top > bottom:
            raise ValueError("Inverted AFP box")
        box = BoundingBox(l=left, t=top, r=right, b=bottom, coord_origin=CoordOrigin.TOPLEFT)
        mark = _Mark(index, box, text, upright, image)
        if reading_order == "source" and not detect_tables:
            _emit(doc, page, mark)
        else:
            marks.append(mark)
    flush_page()
    if attributes:
        doc.body.meta = BaseMeta(afp__metadata=attributes)
    return doc


def _font_map(specs: Iterable[str]) -> dict[str, str]:
    result = {}
    for spec in specs:
        name, _, charset = spec.partition("=")
        if not name.strip() or not charset.strip() or "=" in charset:
            raise ValueError("--font expects NAME=CHARSET")
        if name in result:
            raise ValueError(f"Duplicate --font mapping for {name}")
        result[name] = charset
    return result


def convert(path: Path, *, charset: str,
            named_charsets: Mapping[str, str] | None = None, embed_images: bool = False,
            reading_order: str = "source", detect_tables: bool = False,
            metadata: bool = False, nop_profile: Path | None = None) -> DoclingDocument:
    """Convert AFP locally. Private attributes require explicit metadata selection."""
    if nop_profile is not None and not metadata:
        raise ValueError("NOP profiles require metadata=True")
    deps = (TARGET / "classpath.txt").read_text(encoding="utf-8").strip()
    classpath = os.pathsep.join((str(TARGET / "classes"), deps))
    command = ["java"]
    if embed_images:
        command.append("-Dafp.docling.embedImages=true")
    if metadata:
        command.append("-Dafp.docling.metadata=true")
        if nop_profile is not None:
            command.append("-Dafp.docling.nopProfile=" + str(nop_profile.resolve()))
    command.extend(["-cp", classpath, str(HERE / "AfpDocling.java"), str(path.resolve()), charset])
    if named_charsets:
        for name, encoding in named_charsets.items():
            command.extend([name, encoding])
    with subprocess.Popen(command, stdout=subprocess.PIPE, encoding="ascii") as process:
        try:
            doc = _document(path.name, process.stdout, reading_order=reading_order,
                            detect_tables=detect_tables, metadata=metadata)
        except BaseException:
            process.kill()
            raise
        if status := process.wait():
            raise subprocess.CalledProcessError(status, command)
    if not doc.pages:
        raise ValueError("AFP contained no pages")
    return doc


def export_page_markdown(doc: DoclingDocument) -> str:
    """Export the page content without the adapter's private AFP attributes."""
    return doc.export_to_markdown(blocked_meta_names={"afp__metadata"})


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--charset", required=True, help="Initial font code page, e.g. IBM500")
    parser.add_argument("--font", metavar="NAME=CHARSET", action="append", default=[],
                        help="Set a named font's Java charset. Repeat for additional fonts.")
    parser.add_argument("--embed-images", action="store_true", help="Include native PNG or JPEG pixels.")
    parser.add_argument("--metadata", action="store_true",
                        help="Include decoded logical tags and index entries, which may contain private data.")
    parser.add_argument("--nop-profile", type=Path, metavar="FILE",
                        help="Decode matching NOP fields with this local profile. Requires --metadata.")
    parser.add_argument("--reading-order", choices=ORDERS, default="source",
                        help="Keep source order (default), order by rows or infer a two-column layout.")
    parser.add_argument("--detect-tables", action="store_true",
                        help="Convert aligned grids of text runs to Docling tables.")
    args = parser.parse_args()
    if args.nop_profile is not None and not args.metadata:
        parser.error("--nop-profile requires --metadata")
    try:
        named = _font_map(args.font)
    except ValueError as exc:
        parser.error(str(exc))
    doc = convert(args.input, charset=args.charset, named_charsets=named, embed_images=args.embed_images,
                  reading_order=args.reading_order, detect_tables=args.detect_tables,
                  metadata=args.metadata, nop_profile=args.nop_profile)
    data = doc.model_dump_json(exclude_none=True)
    with args.output.open("x", encoding="utf-8") as output:
        output.write(data + "\n")


if __name__ == "__main__":
    main()
