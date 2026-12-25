from PIL import Image
from pathlib import Path
root = Path("target/interoperability/layout")
ref = Image.open(root / "reference72-1.png").convert("L")
def runs(image, horizontal):
    width, height = image.size
    result = []
    for fixed in range(height if horizontal else width):
        start = None
        length = width if horizontal else height
        for moving in range(length + 1):
            dark = moving < length and image.getpixel((moving, fixed) if horizontal else (fixed, moving)) < 220
            if dark and start is None:
                start = moving
            if not dark and start is not None:
                if moving - start >= (100 if horizontal else 20):
                    result.append((fixed, start, moving))
                start = None
    return result
for variant in ("default", "antialias", "fractional", "quality"):
    rgba = Image.open(root / f"raster/{variant}-1.png").convert("RGBA")
    white = Image.new("RGBA", rgba.size, "white")
    white.alpha_composite(rgba)
    actual = white.convert("L")
    assert actual.size == ref.size
    for horizontal in (True, False):
        expected = runs(ref, horizontal)
        observed = runs(actual, horizontal)
        assert expected, ("Missing reference rules", horizontal)
        matched = sum(any(abs(f-g) <= 1 and abs(a-c) <= 2 and abs(b-d) <= 2
                          for g,c,d in observed) for f,a,b in expected)
        print(f"{variant}: horizontal={horizontal} matched={matched}/{len(expected)}")
        assert matched == len(expected), (variant, horizontal, expected, observed)
