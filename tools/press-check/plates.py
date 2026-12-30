# SPDX-License-Identifier: MIT
"""Compare four local PDF exports against the four JPEG planes of the pinned bim.afp."""
import argparse
from hashlib import sha256
from os import pathsep
from pathlib import Path
import struct
import subprocess
from tempfile import TemporaryDirectory
from xml.etree import ElementTree

from pypdf import PdfReader

ROOT = Path(__file__).resolve().parents[2]
CHANNELS = 'CMYK'
SIZE = (711, 497)
BIM = 'ef9e2670e934a18e72c66ad0dd7860e02f964688f32a527d8becae0540c078d0'
FOGRA39L = 'b35713ef7eff09349d4c3249e5f377736d06d8a2671c54712971a3546bf17c57'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def pinned(source, expected):
    with source.open('rb') as handle:
        data = handle.read(16_777_217)
    require(len(data) <= 16_777_216 and sha256(data).hexdigest() == expected,
            f'Expected SHA-256 {expected} for {source}')
    return data


def split_jpegs(afp, work):
    # This fixture has a single tile, with each FE9C segment in its own
    # non-extended, unpadded Image Picture Data field. No AFP reader calls.
    planes = [bytearray() for _ in CHANNELS]
    fragments = []
    pos = 0
    while pos < len(afp):
        marker, size, kind, flags = struct.unpack_from('>BH3sB', afp, pos)
        end = pos + 1 + size
        require(marker == 0x5a and 8 <= size and end <= len(afp) and flags == 0,
                f'Unexpected field at byte {pos}')
        payload = afp[pos + 9:end]
        pos = end
        if kind != bytes.fromhex('d3eefb') or not payload.startswith(b'\xfe\x9c'):
            continue
        length, band, reserved = struct.unpack_from('>HBH', payload, 2)
        require(length == len(payload) - 4 and 1 <= band <= 4 and reserved == 0,
                f'Unexpected band before byte {pos}')
        planes[band - 1].extend(payload[7:])
        fragments.append(band)
    require(fragments == [1, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4], 'Unexpected JPEG fragment order')
    for name, jpeg in zip(CHANNELS, planes, strict=True):
        require(jpeg[:2] == b'\xff\xd8' and jpeg[-2:] == b'\xff\xd9', f'Incomplete {name} JPEG')
        (work / f'{name}.jpg').write_bytes(jpeg)


def compare_libjpeg(work):
    # Different integer and floating point IDCT implementations can round
    # differently. Report this comparison separately from the exact gates.
    try:
        from PIL import Image, ImageChops
    except ImportError:
        print('Pillow unavailable, skipping independent JPEG comparison')
        return
    for name in CHANNELS:
        with Image.open(work / f'{name}.jpg') as jpeg:
            require(jpeg.mode == 'L' and jpeg.size == SIZE, f'Unexpected {name} JPEG geometry')
            ref = Image.frombytes('L', SIZE, (work / f'{name}.raw').read_bytes())
            delta = ImageChops.difference(jpeg, ref)
            histogram = delta.histogram()
            error = sum(i * count for i, count in enumerate(histogram))
            print(f'Pillow {name} exact={histogram[0]}/{sum(histogram)} '
                  f'meanAbs={error / sum(histogram):.8f} max={delta.getextrema()[1]}')


def verify_pdf(path, expected, profile):
    reader = PdfReader(path, strict=True)
    require(len(reader.pages) == 1, 'Expected one page')
    root = reader.root_object
    vt = path.stem.startswith('vt1')
    xmp = ElementTree.fromstring(root['/Metadata'].get_data())
    props = {key: value for node in xmp.iter() for key, value in node.attrib.items()}
    require(props.get('{http://www.npes.org/pdfx/ns/id/}GTS_PDFXVersion') == 'PDF/X-4',
            'Missing PDF/X-4 identification')
    version = props.get('{http://www.npes.org/pdfvt/ns/id/}GTS_PDFVTVersion')
    require(version == ('PDF/VT-1' if vt else None) and ('/DPartRoot' in root) == vt,
            'Unexpected PDF/VT identification')
    intents = root['/OutputIntents']
    require(len(intents) == 1, 'Expected one output intent')
    intent = intents[0].get_object()
    require(intent['/S'] == '/GTS_PDFX' and intent['/DestOutputProfile'].get_data() == profile,
            'Output profile differs from supplied press profile')
    page = reader.pages[0]
    draws = [args[0] for args, op in page.get_contents().operations if op == b'Do']
    require(len(draws) == 1, 'Expected a single image invocation')
    image = page['/Resources']['/XObject'][draws[0]]
    require(image['/Subtype'] == '/Image' and (image['/Width'], image['/Height']) == SIZE
            and image['/ColorSpace'] == '/DeviceCMYK' and image['/BitsPerComponent'] == 8
            and all(key not in image for key in ('/Decode', '/SMask', '/Mask')),
            'Expected an opaque 8-bit process image with default decoding')
    actual = image.get_data()
    require(len(actual) == SIZE[0] * SIZE[1] * 4, 'Unexpected sample count')
    for c, name in enumerate(CHANNELS):
        samples = actual[c::4]
        if samples != expected[c]:
            i = next(i for i, (a, b) in enumerate(zip(samples, expected[c], strict=True)) if a != b)
            raise ValueError(f'{path.name} changed {name} at ({i % SIZE[0]},{i // SIZE[0]}) '
                             f'from {expected[c][i]} to {samples[i]}')
    print(f'{path.name} exact channels={len(actual)} CMYK sha256={sha256(actual).hexdigest()}')


def verify_tiffsep(path, expected):
    # At exactly one sample per point, a RIP honoring the embedded output
    # intent should preserve the plates. TIFF gray is white at 255.
    from PIL import Image, ImageChops
    with TemporaryDirectory(dir=path.parent) as tmp:
        subprocess.run(['gs', '-q', '-dSAFER', '-dBATCH', '-dNOPAUSE', '-dUsePDFX3Profile',
                        '-sDEVICE=tiffsep', '-r72', '-sOutputFile=proof.tif', str(path.resolve())],
                       check=True, timeout=60, cwd=tmp)
        for channel, plane in zip(('Cyan', 'Magenta', 'Yellow', 'Black'), expected, strict=True):
            with Image.open(Path(tmp) / f'proof({channel}).tif') as sheet:
                require(sheet.size == SIZE and sheet.mode == 'L', f'Unexpected {channel} plate geometry')
                require(ImageChops.invert(sheet).tobytes() == plane, f'{path.name} changed {channel} on RIP')
    print(f'{path.name} tiffsep all four plates exact')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('bim', type=Path)
    parser.add_argument('fogra39l', type=Path)
    parser.add_argument('output', type=Path, help='New directory for the four checked PDFs')
    parser.add_argument('--tiffsep', action='store_true', help='Also render with local Ghostscript and check each plate')
    args = parser.parse_args()
    require(not args.output.exists(), 'Choose a new output directory')
    afp = pinned(args.bim, BIM)
    profile = pinned(args.fogra39l, FOGRA39L)
    target = ROOT / 'target'
    cp = str(target / 'classes') + pathsep + (target / 'classpath.txt').read_text().strip()
    with TemporaryDirectory(dir=args.output.parent) as temp:
        work = Path(temp)
        (work / 'bim.afp').write_bytes(afp)
        (work / 'press.icc').write_bytes(profile)
        split_jpegs(afp, work)
        subprocess.run(['java', '-Xmx128m', '-cp', cp, str(Path(__file__).with_name('PlateProof.java')),
                        str(work)], check=True)
        expected = [(work / f'{c}.raw').read_bytes() for c in CHANNELS]
        require(all(len(p) == SIZE[0] * SIZE[1] for p in expected), 'Unexpected plane size')
        compare_libjpeg(work)
        pdfs = [work / f'{name}.pdf' for name in ('x4', 'x4-icc', 'vt1', 'vt1-icc')]
        for pdf in pdfs:
            verify_pdf(pdf, expected, profile)
            if args.tiffsep:
                verify_tiffsep(pdf, expected)
        args.output.mkdir(mode=0o700)
        for pdf in pdfs:
            pdf.rename(args.output / pdf.name)


if __name__ == '__main__':
    main()
