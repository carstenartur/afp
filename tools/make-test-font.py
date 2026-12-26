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

# Independent color formats, all using the same two synthetic characters.
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables.otTables import PaintFormat as PF, CompositeMode
from fontTools.ttLib.tables.sbixStrike import Strike
from fontTools.ttLib.tables.sbixGlyph import Glyph
import struct
import zlib

def clipped(fill):
    return dict(Format=PF.PaintGlyph, Glyph="back", Paint=fill)


def gradient(kind, **coords):
    return clipped(dict(Format=kind, ColorLine=dict(ColorStop=[
        dict(StopOffset=0, PaletteIndex=0, Alpha=1),
        dict(StopOffset=1, PaletteIndex=1, Alpha=1)]), **coords))


font = TTFont("target/boxes.ttf")
font["CPAL"] = buildCPAL([[(1, 0, 0, 1), (0, 0, 1, 1)]])
linear = gradient(PF.PaintLinearGradient, x0=0, y0=0, x1=400, y1=0, x2=0, y2=700)
radial = gradient(PF.PaintRadialGradient, x0=200, y0=350, r0=0, x1=200, y1=350, r1=200)
sweep = gradient(PF.PaintSweepGradient, centerX=200, centerY=350, startAngle=0, endAngle=360)
multiply = dict(Format=PF.PaintComposite, CompositeMode=CompositeMode.MULTIPLY,
                BackdropPaint=linear, SourcePaint=dict(Format=PF.PaintGlyph, Glyph="front",
                Paint=dict(Format=PF.PaintSolid, PaletteIndex=1, Alpha=1)))
solid = clipped(dict(Format=PF.PaintSolid, PaletteIndex=1, Alpha=1))
font["COLR"] = buildCOLR({"A": solid}, version=1)
font.save("target/solid.ttf")
shifted = dict(Format=PF.PaintTranslate, dx=100, dy=0, Paint=linear)
font["COLR"] = buildCOLR({"A": shifted}, version=1, clipBoxes={"A": (200, 0, 400, 700)})
font.save("target/clip.ttf")
for name, first, second in [("gradients", linear, radial), ("paint", sweep, multiply)]:
    font["COLR"] = buildCOLR({"A": first, "B": second}, version=1)
    font.save(f"target/{name}.ttf")

del font["COLR"]
del font["CPAL"]
font["SVG "] = newTable("SVG ")
font["SVG "].docList = [('''<svg xmlns="http://www.w3.org/2000/svg" overflow="visible">
<g id="glyph1"><rect width="400" height="700" y="-700" fill="#00ff00"/></g>
<path id="glyph2" d="M0 -500 H400 V0 H0 Z" fill="#0000ff"/></svg>''', 1, 2)]
font["SVG "].compressed = True
font.save("target/svg.ttf")
del font["SVG "]


def chunk(tag, data):
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))


png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 4, 6, 8, 6, 0, 0, 0)) +
       chunk(b"IDAT", zlib.compress((b"\0" + b"\xff\x80\0\xff"*4)*6)) + chunk(b"IEND", b""))
font["sbix"] = newTable("sbix")
strike = Strike(ppem=10)
strike.glyphs["A"] = Glyph(glyphName="A", originOffsetY=-1, graphicType="png ", imageData=png)
font["sbix"].strikes = {10: strike}
font.save("target/bitmap.ttf")

# Encoded strikes and a duplicate retaining its own bearings.
from io import BytesIO
from PIL import Image
for tag, codec in [("jpg ", "JPEG"), ("tiff", "TIFF")]:
    encoded = BytesIO()
    Image.new("RGB", (4, 6), (50, 100, 150)).save(encoded, codec)
    strike.glyphs["A"] = Glyph(glyphName="A", originOffsetY=-1, graphicType=tag, imageData=encoded.getvalue())
    strike.glyphs["B"] = Glyph(glyphName="B", originOffsetX=1, graphicType="dupe", referenceGlyphName="A")
    font.save(f"target/{codec.lower()}.ttf")

# CBDT format 1 small metrics, two BGRA pixels, one CBLC format 1 index.
from fontTools.ttLib.tables.DefaultTable import DefaultTable
del font["sbix"]
def table(tag, content):
    font[tag] = DefaultTable(tag)
    font[tag].data = content

pixels = bytes([1, 2, 0, 1, 2, 0, 64, 128, 128, 255, 0, 0, 255])
table("CBDT", struct.pack(">I", 0x30000) + pixels)
table("CBLC", struct.pack(">IIIIII", 0x30000, 1, 56, 24, 1, 0) + bytes(24) +
      struct.pack(">HHBBBBHHIHHIII", 1, 1, 10, 10, 32, 1, 1, 1, 8, 1, 1, 4, 0, len(pixels)))
font.save("target/raw.ttf")

from base64 import b64encode
font = TTFont("target/boxes.ttf")
del font["COLR"]
font["SVG "] = newTable("SVG ")
font["SVG "].docList = [('''<svg xmlns="http://www.w3.org/2000/svg" overflow="visible"
 xmlns:xlink="http://www.w3.org/1999/xlink">
<style>.accent {fill:var(--color0, yellow)}</style>
<defs><mask id="m" maskUnits="userSpaceOnUse" x="0" y="0" width="400" height="700"><circle cx="200" cy="350" r="180" fill="white"/></mask></defs>
<g id="glyph1" transform="translate(0,-700)"><rect class="accent" mask="url(#m)" width="400" height="700"/></g>
<g id="glyph2" transform="translate(0,-600)"><image width="400" height="600" xlink:href="data:image/png;base64,%s"/></g>
</svg>''' % b64encode(png).decode("ascii"), 1, 2)]
font.save("target/styled.ttf")
