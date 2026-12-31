"""Generate a small synthetic CMYK to Lab test profile and JVM reference."""
from io import BytesIO
from itertools import product
from pathlib import Path
from struct import pack
import subprocess
from core_classpath import portable, with_portable
from PIL import Image


def profile():
    # ICC v2 lut8Type with identity shapers and 16 distinct Lab corners.
    header = bytearray(128)
    header[8:24] = bytes.fromhex('02400000') + b'prtrCMYKLab '
    header[24:36] = pack('>6H', 2026, 1, 1, 0, 0, 0)
    header[36:40] = b'acsp'
    white = pack('>3I', 63190, 65536, 54061)
    header[68:80] = white
    matrix = pack('>9I', *(65536 if i % 4 == 0 else 0 for i in range(9)))
    corners = b''.join(bytes([190-85*k-10*(c+m+y), 128+26*(m-c), 128+24*y-12*(m+c)])
                       for c, m, y, k in product(range(2), repeat=4))
    lut = (b'mft1' + bytes(4) + bytes([4, 3, 2, 0]) + matrix +
           bytes(range(256))*4 + corners + bytes(range(256))*3)
    tags = (pack('>I', 2) + b'wtpt' + pack('>II', 156, 20) +
            b'A2B0' + pack('>II', 176, len(lut)))
    header[:4] = pack('>I', 176 + len(lut))
    return header + tags + b'XYZ ' + bytes(4) + white + lut


def fixture(field):
    root = Path('target/consumer')
    (root/'synthetic.icc').write_bytes(profile())
    src = Path('src/main/java/io/github/carstenartur/afp')
    subprocess.run(['javac', '-cp', portable(), '-d', 'target/icc-reference', src/'CmykTransform.java',
                    src/'IccCmykTransform.java', 'tools/teavm/IccGrid.java'], check=True)
    subprocess.run(['java', '-cp', with_portable('target/icc-reference'), 'io.github.carstenartur.afp.IccGrid',
                    root/'synthetic.icc', root], check=True)

    # Single constant tile. Four lossless DC values at grid coordinates 4,8,2,6.
    data = bytes.fromhex('70009101ff febb00020000 8c00 b5080000000000000000 b609000000200000001801'
                         '95028301960120980504080808089b09000400000008080808')
    for band, value in enumerate([64, 128, 32, 96], 1):
        output = BytesIO()
        Image.new('L', (32, 24), value).save(output, 'JPEG', quality=100)
        data += bytes.fromhex('fe9c') + pack('>HBxx', len(output.getvalue())+3, band) + output.getvalue()
    data += bytes.fromhex('8d0093007100')
    h = bytes.fromhex
    doc = (field('d3a8a8') + field('d3a8af') + field('d3a8c9') +
           field('d3a6af', h('000009600960000700000900000000')) + field('d3a9c9') +
           field('d3a8fb') + field('d3a8c7') + field('d3a66b', h('034301084b00000bb80bb8094c02000020000018')) +
           field('d3ac6b', h('011700000000000000002d000000000000000000002d0001')) +
           field('d3abfb', h('0005030410')) + field('d3a6fb', h('000bb80bb800200018')) + field('d3a9c7') +
           field('d3eefb', data) + field('d3a9fb') + field('d3a9af') + field('d3a9a8'))
    (root/'icc.afp').write_bytes(doc)
