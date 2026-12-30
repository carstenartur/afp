# SPDX-License-Identifier: MIT
"""Independent offline PPML layouts and raster expectations. Run from the repository root."""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import subprocess
import sys
import tempfile
from xml.etree import ElementTree as ET
from zipfile import ZipFile, ZIP_DEFLATED

from PIL import Image, ImageChops

NS = 'urn://www.podi.org/ppml/ppml3'
CP = 'ppml/target/classes:' + Path('ppml/target/classpath.txt').read_text().strip()


def tool(*args, expected=0):
    result = subprocess.run(['java', '-Xmx384m', '-cp', CP, 'io.github.carstenartur.ppml.PpmlTool', *args],
                            capture_output=True, text=True)
    assert result.returncode == expected, (result.returncode, result.stdout, result.stderr)
    return result.stdout.splitlines()


def asset():
    if len(sys.argv) == 2:
        # CC0 sample.jpg, domdomegg/sample-files at d2baa46a5927e00df94f95c6785cefd37d44b360
        data = Path(sys.argv[1]).read_bytes()
        assert sha256(data).hexdigest() == '222b1b549832a367667d5e1188e1f3abcc43dc6576e4a6c09ed89356f66bf146'
        return 'image/jpeg', 'assets/grid.jpg', data
    assert len(sys.argv) == 1
    image = Image.new('RGB', (200, 200), '#542788')
    image.paste('#4dac26', (0, 0, 100, 60))
    image.paste('#ffcc33', (80, 90, 180, 193))
    data = BytesIO()
    image.save(data, format='PNG')
    return 'image/png', 'assets/grid.png', data.getvalue()


def reference(directory):
    mime, name, data = asset()
    image = Image.open(BytesIO(data)).convert('RGB')
    assert image.size == (200, 200)
    root = ET.Element('PPML', Version='3.0', xmlns=NS)
    add = ET.SubElement
    add(root, 'PAGE_DESIGN', TrimBox='0 0 360 288')
    obj = add(root, 'REUSABLE_OBJECT')
    source = add(add(obj, 'OBJECT', Position='8 12'), 'SOURCE', Format=mime, Dimensions='200 200')
    add(source, 'EXTERNAL_DATA', Src=name)
    add(add(obj, 'OCCURRENCE_LIST'), 'OCCURRENCE', Name='grid', Scope='PPML')
    group = add(root, 'DOCUMENT_SET', Label='batch')
    for number, position in enumerate(('16 18', '127 54'), 1):
        page = add(add(group, 'DOCUMENT', Label=f'record{number}'), 'PAGE', Label=f'grid{number}')
        add(add(page, 'MARK', Position=position), 'OCCURRENCE_REF', Ref='grid')
    archive = directory / 'independent.zip'
    with ZipFile(archive, 'w', ZIP_DEFLATED) as package:
        package.writestr(name, data)
        package.writestr('grid.ppml', ET.tostring(root, encoding='utf-8', xml_declaration=True))
    output = directory / 'proof.pdf'
    tool('pdf', archive, output)
    subprocess.run(['pdftocairo', '-png', '-r', '72', output, directory / 'page'], check=True)
    assert len(list(directory.glob('page-*.png'))) == 2
    for number, corner in enumerate(((24, 58), (135, 22)), 1):
        expected = Image.new('RGB', (360, 288), 'white')
        expected.paste(image, corner)
        with Image.open(directory / f'page-{number}.png') as rendered:
            assert rendered.size == expected.size
            difference = ImageChops.difference(rendered.convert('RGB'), expected)
            assert difference.getbbox() is None, (number, difference.getextrema())
    print(f'{mime} reference passed for 207360 pixels')


def check_writer(directory):
    jobs = directory / 'generated'
    subprocess.run(['java', '-cp', CP, 'examples/MakeCookbookJob.java', jobs], check=True)
    archive = directory / 'from-afp.zip'
    tool('from-groups', jobs / 'job.afp', archive, '144')
    # Parse the package with Python, without reading a model back from the Java writer.
    with ZipFile(archive) as package:
        assert package.testzip() is None
        assert set(package.namelist()) == {'job.ppml', 'images/r1.png'}
        manifest = ET.fromstring(package.read('job.ppml'))
        assert manifest.tag == f'{{{NS}}}PPML' and manifest.get('Version') == '3.0'
        ns = {'': NS}
        docs = manifest.findall('JOB/DOCUMENT', ns)
        assert [len(doc.findall('PAGE', ns)) for doc in docs] == [2, 1]
        objects = manifest.findall('REUSABLE_OBJECT', ns)
        assert len(objects) == 1
        ref = objects[0].find('OCCURRENCE_LIST/OCCURRENCE', ns).get('Name')
        assert [node.get('Ref') for node in manifest.findall('.//OCCURRENCE_REF', ns)] == [ref] * 3
        name = objects[0].find('OBJECT/SOURCE/EXTERNAL_DATA', ns).get('Src')
        with Image.open(BytesIO(package.read(name))) as image:
            assert image.size == (144, 144)
            image.verify()
    same = tool('compare', jobs / 'job.afp', archive, '144')
    assert same == ['left,right,kind,ambiguous', '1,1,SAME,true', '2,2,SAME,true', '3,3,SAME,true']
    changed = tool('compare', jobs / 'darker.afp', archive, '144', expected=1)
    assert changed == same[:3] + ['3,3,CHANGED,true']
    assert not tool('compare', archive, jobs / 'absent.afp', '144', expected=2)
    print('Verified two recipients, one shared object, three placements and comparison exit codes')


if __name__ == '__main__':
    if not __debug__:
        raise RuntimeError('Run without Python optimization to keep assertions enabled')
    with tempfile.TemporaryDirectory() as work:
        reference(Path(work))
        check_writer(Path(work))
