"""Generate an original two-master font with overlapping COLR layers. No external font data."""
from pathlib import Path
from tempfile import TemporaryDirectory
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.designspaceLib import DesignSpaceDocument
from fontTools.varLib import build
from fontTools.colorLib.builder import buildCOLR, buildCPAL


def box(left, bottom, right, top):
    pen = TTGlyphPen(None)
    pen.moveTo((left, bottom))
    for point in [(left, top), (right, top), (right, bottom)]:
        pen.lineTo(point)
    pen.closePath()
    return pen.glyph()


def master(path, width):
    glyphs = {
        ".notdef": box(0, 0, 200, 200),
        "A": box(0, 0, width, 700),
        "B": box(0, 0, width, 500),
        "back": box(0, 0, width, 700),
        "front": box(0, 200, 200, 500),
    }
    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(list(glyphs))
    fb.setupCharacterMap({65: "A", 66: "B"})
    fb.setupGlyf(glyphs)
    fb.setupHorizontalMetrics({g: (width + 100, 0) for g in glyphs})
    fb.setupHorizontalHeader(ascent=800, descent=-200)
    fb.setupNameTable({"familyName": "AFP Boxes", "styleName": "Regular",
                       "fullName": "AFP Boxes Regular", "psName": "AFPBoxes-Regular"})
    fb.setupOS2()
    fb.setupPost()
    fb.setupMaxp()
    fb.save(path)


with TemporaryDirectory() as tmp:
    doc = DesignSpaceDocument()
    doc.addAxisDescriptor(name="Width", tag="wdth", minimum=100, default=100, maximum=200)
    for value in (100, 200):
        path = str(Path(tmp) / f"boxes-{value}.ttf")
        master(path, 4 * value)
        doc.addSourceDescriptor(path=path, name=str(value), location={"Width": value})
    font, _, _ = build(doc)
    font["COLR"] = buildCOLR({"A": [("back", 0), ("front", 1)]}, version=0)
    font["CPAL"] = buildCPAL([[(1, 0, 0, 1), (0, 0, 1, .5)],
                              [(0, 1, 0, 1), (1, 1, 0, 1)]])
    Path("target").mkdir(exist_ok=True)
    font.save("target/boxes.ttf")
