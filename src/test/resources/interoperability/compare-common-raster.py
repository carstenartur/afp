from PIL import Image, ImageChops
from pathlib import Path
root = Path("target/interoperability/visual")
for page in (1, 2):
    a = Image.open(root / f"reference-{page}.png").convert("L")
    b = Image.open(root / f"common-{page}.png").convert("L")
    assert a.size == b.size, (a.size, b.size)
    a = a.point(lambda v: 255 if v < 200 else 0)
    b = b.point(lambda v: 255 if v < 200 else 0)
    union = ImageChops.lighter(a, b).histogram()[255]
    intersection = ImageChops.darker(a, b).histogram()[255]
    assert union > 0
    print(f"Page {page}: common Poppler rasterizer ink IoU={intersection/union:.6f}")
