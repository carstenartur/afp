from PIL import Image, ImageChops
from pathlib import Path
root = Path("target/interoperability/visual")
for page in (1, 2):
    reference = Image.open(root / f"reference-{page}.png").convert("RGB")
    svg = Image.open(root / f"svg-{page}.png").convert("RGBA")
    white = Image.new("RGBA", svg.size, "white")
    white.alpha_composite(svg)
    rendered = white.convert("RGB")
    print(f"Page {page}: reference={reference.size} SVG={rendered.size}")
    width = max(reference.width, rendered.width)
    height = max(reference.height, rendered.height)
    a = Image.new("RGB", (width, height), "white")
    b = a.copy()
    a.paste(reference, (0, 0))
    b.paste(rendered, (0, 0))
    diff = ImageChops.difference(a, b)
    diff.save(root / f"difference-{page}.png")
    ink_a = a.convert("L").point(lambda v: 255 if v < 200 else 0)
    ink_b = b.convert("L").point(lambda v: 255 if v < 200 else 0)
    union = ImageChops.lighter(ink_a, ink_b)
    intersection = ImageChops.darker(ink_a, ink_b)
    union_count = union.histogram()[255]
    intersection_count = intersection.histogram()[255]
    assert union_count and ink_a.getbbox() and ink_b.getbbox(), "Blank page in visual comparison"
    print(f"Page {page}: ink IoU={intersection_count/union_count:.6f}; reference bounds={ink_a.getbbox()}; SVG bounds={ink_b.getbbox()}")
    crop = union.getbbox()
    a.crop(crop).save(root / f"reference-crop-{page}.png")
    b.crop(crop).save(root / f"svg-crop-{page}.png")
    diff.crop(crop).save(root / f"difference-crop-{page}.png")
    changed = sum(count for value, count in enumerate(diff.convert("L").histogram()) if value > 0)
    print(f"Page {page}: differing luminance pixels={changed}/{width*height}")
