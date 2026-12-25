from PIL import Image, ImageChops
from pathlib import Path
root = Path("target/interoperability")
for page in (1, 2):
    a = Image.open(root / f"visual/reference72-{page}.png").convert("RGB")
    rgba = Image.open(root / f"raster/page-{page}.png").convert("RGBA")
    white = Image.new("RGBA", rgba.size, "white")
    white.alpha_composite(rgba)
    b = white.convert("RGB")
    assert a.size == b.size, (a.size, b.size)
    diff = ImageChops.difference(a, b)
    diff.save(root / f"visual/java2d-difference-{page}.png")
    a = a.convert("L").point(lambda v: 255 if v < 200 else 0)
    b = b.convert("L").point(lambda v: 255 if v < 200 else 0)
    assert a.getbbox() and b.getbbox(), "Blank raster page"
    union = ImageChops.lighter(a, b).histogram()[255]
    intersection = ImageChops.darker(a, b).histogram()[255]
    print(f"Page {page}: Java2D 72dpi ink IoU={intersection/union:.6f}; reference bounds={a.getbbox()}; raster bounds={b.getbbox()}")
    for variant in ("default", "antialias", "fractional", "quality"):
        quality = Image.open(root / f"raster/{variant}-{page}.png").convert("RGBA")
        white = Image.new("RGBA", quality.size, "white")
        white.alpha_composite(quality)
        q = white.convert("L").point(lambda v: 255 if v < 200 else 0)
        assert q.size == a.size and q.getbbox()
        q_union = ImageChops.lighter(a, q).histogram()[255]
        q_intersection = ImageChops.darker(a, q).histogram()[255]
        print(f"Page {page}: Java2D {variant} ink IoU={q_intersection/q_union:.6f}; delta={q_intersection/q_union-intersection/union:+.6f}; bounds={q.getbbox()}")
        ImageChops.difference(a, q).save(root / f"visual/java2d-{variant}-mask-difference-{page}.png")
