"""Pack locally and check the exact files a consumer would receive."""
import json
from pathlib import Path
import subprocess
import shutil
import tarfile

root = Path('target/viewer')
metadata, = json.loads(subprocess.check_output(
    ['npm', 'pack', '--json', '--ignore-scripts', '--pack-destination', '..'], cwd=root))
expected = {'package.json', 'index.d.ts', 'index.mjs', 'ppml.mjs', 'worker.mjs', 'icc.mjs', 'fonts.mjs', 'colr.mjs', 'vector.mjs', 'portable.mjs', 'icc.wasm','licenses/LittleCMS.txt','fonts.wasm', 'licenses/FreeType.txt', 'preview.mjs','preview-runtime.mjs','preview.wasm', 'direction.mjs', 'cp500.mjs',
            'LICENSE', 'NOTICE', 'README.md', 'licenses/Unicode.txt', 'licenses/ANTLR.txt', 'licenses/Apache-2.0.txt'}
with tarfile.open(Path('target') / metadata['filename']) as archive:
    assert {member.name for member in archive} == {'package/' + path for path in expected}
    consumer = Path('target/consumer')
    consumer.mkdir(exist_ok=True)
    for path in expected:
        source = root if path in {'icc.wasm','licenses/LittleCMS.txt','fonts.wasm','licenses/FreeType.txt','preview.mjs','preview-runtime.mjs','preview.wasm', 'direction.mjs', 'cp500.mjs'} else Path('tools/teavm/viewer' if path.endswith('.mjs') else 'tools/teavm/npm')
        original = Path('LICENSE') if path == 'LICENSE' else source / path
        assert archive.extractfile('package/' + path).read() == original.read_bytes(), path
        # Include every notice when moving the unpacked package between CI hosts.
        (consumer / path).parent.mkdir(parents=True,exist_ok=True)
        (consumer / path).write_bytes(archive.extractfile('package/' + path).read())
for name in ['index.html', 'viewer.mjs', 'inspector.mjs', 'validator.mjs', 'fields.mjs', 'outline.mjs', 'outline-worker.mjs', 'outline-model.mjs', 'text-search.mjs', 'compare.mjs', 'extract.mjs', 'nop-profile.mjs', 'demo.html', 'demo.mjs']:
    shutil.copyfile(root/name, consumer/name)
shutil.copyfile(root/'demo.css', consumer/'demo.css')
print(metadata['id'], metadata['size'], 'bytes', metadata['integrity'])
shutil.copytree(root/'samples',consumer/'samples',dirs_exist_ok=True)
