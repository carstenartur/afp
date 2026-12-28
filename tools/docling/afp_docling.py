# SPDX-License-Identifier: MIT
"""Convert a local AFP file to a DoclingDocument without a PDF or OCR pass."""

import argparse
from base64 import b64decode
from math import isfinite
import os
from pathlib import Path
import subprocess
from typing import Iterable

from docling_core.types.doc.base import BoundingBox, CoordOrigin, Size
from docling_core.types.doc.document import DoclingDocument, ProvenanceItem
from docling_core.types.doc.labels import DocItemLabel


HERE = Path(__file__).resolve().parent
TARGET = HERE.parents[1] / "target"


def _number(value: str) -> float:
    result = float(value)
    if not isfinite(result):
        raise ValueError("Non-finite AFP coordinate")
    return result


def _document(name: str, records: Iterable[str]) -> DoclingDocument:
    doc = DoclingDocument(name=name)
    page = 0
    for line in records:
        match line.split():
            case ["P", width, height]:
                w, h = _number(width), _number(height)
                if min(w, h) <= 0:
                    raise ValueError("Invalid AFP page size")
                page += 1
                doc.add_page(page_no=page, size=Size(width=w, height=h))
                continue
            case ["T", l, t, r, b, payload] if page:
                text = b64decode(payload, validate=True).decode("utf-8")
            case ["I", l, t, r, b] if page:
                text = None
            case _:
                raise ValueError("Invalid AFP bridge record")

        left, top, right, bottom = map(_number, (l, t, r, b))
        if left > right or top > bottom:
            raise ValueError("Inverted AFP box")
        box = BoundingBox(l=left, t=top, r=right, b=bottom, coord_origin=CoordOrigin.TOPLEFT)
        prov = ProvenanceItem(page_no=page, bbox=box, charspan=(0, len(text or "")))
        if text is None:
            doc.add_picture(prov=prov)
        else:
            doc.add_text(label=DocItemLabel.TEXT, text=text, prov=prov)
    return doc


def convert(path: Path, *, charset: str) -> DoclingDocument:
    """Supply the Java charset of the initial AFP font, for example IBM500."""
    deps = (TARGET / "classpath.txt").read_text(encoding="utf-8").strip()
    classpath = os.pathsep.join((str(TARGET / "classes"), deps))
    command = ["java", "-cp", classpath, str(HERE / "AfpDocling.java"), str(path.resolve()), charset]
    with subprocess.Popen(command, stdout=subprocess.PIPE, encoding="ascii") as process:
        try:
            doc = _document(path.name, process.stdout)
        except BaseException:
            process.kill()
            raise
        if status := process.wait():
            raise subprocess.CalledProcessError(status, command)
    if not doc.pages:
        raise ValueError("AFP contained no pages")
    return doc


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--charset", required=True, help="Initial font code page, e.g. IBM500")
    args = parser.parse_args()
    doc = convert(args.input, charset=args.charset)
    data = doc.model_dump_json(exclude_none=True)
    with args.output.open("x", encoding="utf-8") as output:
        output.write(data + "\n")


if __name__ == "__main__":
    main()
