"""Compare independently rendered image regions at 72 dpi."""
from pathlib import Path
import sys
from PIL import Image

COLORS = ((255, 0, 0), (0, 128, 0), (0, 0, 255), (255, 255, 0))

def regions(image, color):
    # Separate the two placements by their disjoint vertical extents.
    rows = {}
    for y in range(image.height):
        xs = [x for x in range(image.width)
              if max(abs(a-b) for a,b in zip(image.getpixel((x,y)), color)) <= 35]
        if xs:
            rows[y] = (min(xs), max(xs))
    groups = []
    for y, (left, right) in rows.items():
        if not groups or y > groups[-1][3] + 1:
            groups.append([left, y, right, y])
        else:
            box = groups[-1]
            box[0] = min(box[0], left)
            box[2] = max(box[2], right)
            box[3] = y
    return groups

def main(root):
    ref = Image.open(root / "reference72-1.png").convert("RGB")
    rgba = Image.open(root / "raster/page-1.png").convert("RGBA")
    white = Image.new("RGBA", rgba.size, "white")
    white.alpha_composite(rgba)
    actual = white.convert("RGB")
    assert actual.size == ref.size
    for color in COLORS:
        expected = regions(ref, color)
        observed = regions(actual, color)
        assert len(expected) == len(observed) == 2, (color, expected, observed)
        for a,b in zip(expected, observed):
            assert max(abs(x-y) for x,y in zip(a,b)) <= 2, (color,a,b)
        print(f"Color {color}: reference={expected}, actual={observed}")
    for left, top, right, bottom in regions(ref, COLORS[0]):
        x = round(left + (right-left)*0.22)
        y = round(top + (bottom-top)*0.30)
        assert max(ref.getpixel((x,y))) <= 40, ("Reference marker", x,y)
        assert max(actual.getpixel((x,y))) <= 40, ("Actual marker", x,y)

if __name__ == "__main__":
    main(Path(sys.argv[1]))
