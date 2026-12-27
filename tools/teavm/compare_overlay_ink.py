"""Local diagnostics only for the two digest-checked afplib overlays."""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

from PIL import Image, ImageChops
import zxingcpp


def fields(data):
    offset = 0
    while offset < len(data):
        end = offset + 1 + int.from_bytes(data[offset+1:offset+3], 'big')
        assert data[offset] == 90 and offset+9 <= end <= len(data)
        yield data[offset+3:offset+6].hex(), data[offset:end]
        offset = end


def xafp_overlay(data):
    """Keep the original PTOCA, geometry and font bytes. Omit the barcode."""
    out = bytearray()
    skip = False
    for tag, field in fields(data):
        if tag == 'd3a8eb':
            skip = True
        if not skip:
            body = field[9:]
            if tag == 'd3abc3':
                groups = bytearray()
                for start in (0, 89):
                    group = body[start+2:start+89]
                    group = group.replace(bytes.fromhex('065072007200'), b'')
                    group = group.replace(b'\x1e\x02\xde\0' + 'Arial Regular'.encode('utf-16be'),
                                          b'\x0e\x02\xde\0' + 'Arial'.encode('utf-16be'))
                    assert len(group) == 65
                    groups.extend((2+len(group)).to_bytes(2, 'big') + group)
                body = groups
            if tag == 'd3afd8':
                assert len(body) == 14
                body += bytes(2)  # Make the default orientation explicit.
            out.extend(field[:1] + (8+len(body)).to_bytes(2, 'big') + field[3:9] + body)
        if tag == 'd3a9eb':
            skip = False
    return out


def mask(raw):
    return Image.open(BytesIO(raw)).convert('L').point(lambda i: 255 if i < 140 else 0)


def overlap(a, b):
    assert a.size == b.size
    return ImageChops.darker(a, b).histogram()[255] / ImageChops.lighter(a, b).histogram()[255]


def text_region(image):
    # At 288 dpi the corner marks end before row 60 and the symbol before column 140.
    return image.crop((200, 80, 2380, 3360))


def compare_xafp(jar, data, name, pixels):
    jar = Path(jar).resolve()
    assert sha256(jar.read_bytes()).hexdigest() == 'e2b075ffd903193792247f10f46e9daf55297e1fe378bef0e970b0de24ab25f6'
    with TemporaryDirectory() as folder:
        source = Path(folder) / 'overlay.afp'
        source.write_bytes(xafp_overlay(data))
        run(['java', '-jar', str(jar), '-dpi', '288', str(source)], cwd=folder, check=True, timeout=60)
        ref = mask((source.parent / 'overlay-1.jpg').read_bytes())
    ours = mask(pixels)
    a, b = text_region(ours), text_region(ref)
    deltas = []
    for y in (209.76, *(392.16 + 55.2*i for i in range(7))):
        box = (0, round(4*y)-80-160, a.width, round(4*y)-80+24)
        first, second = a.crop(box).getbbox(), b.crop(box).getbbox()
        assert first and second
        deltas.extend(abs(x-y) for x, y in zip(first, second))
    score = overlap(a, b)
    print(f'{name} xAFP text IoU {score:.5f}, max ink edge delta {max(deltas)} px')
    assert max(deltas) <= 2 and score > .90


def check_modules(data, pixels):
    # BCOCA at (45,2220) in 240/in plus (1,1) in 300/in, 16 mil modules.
    payload, = [f[24:] for tag, f in fields(data) if tag == 'd3eeeb']
    code = zxingcpp.create_barcode(payload.decode('ascii'), zxingcpp.BarcodeFormat.DataMatrix)
    grid = memoryview(code.to_image(add_quiet_zones=False))
    assert grid.shape == (18, 18)
    image = mask(pixels)
    for row in range(18):
        for col in range(18):
            x = int(288*(45/240 + 1/300 + (col+.5)*.016))
            y = int(288*(2220/240 + 1/300 + (row+.5)*.016))
            assert bool(image.getpixel((x, y))) == (grid[row, col] == 0), (row, col)
