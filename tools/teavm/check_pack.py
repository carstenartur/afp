"""Pack locally and check the exact files a consumer would receive."""
import json
from pathlib import Path
import subprocess
import tarfile

root = Path('target/viewer')
metadata, = json.loads(subprocess.check_output(
    ['npm', 'pack', '--json', '--ignore-scripts', '--pack-destination', '..'], cwd=root))
expected = {'package.json', 'index.d.ts', 'index.mjs', 'worker.mjs', 'preview.mjs', 'cp500.mjs',
            'LICENSE', 'NOTICE', 'README.md', 'licenses/ANTLR.txt', 'licenses/Apache-2.0.txt'}
with tarfile.open(Path('target') / metadata['filename']) as archive:
    assert {member.name for member in archive} == {'package/' + path for path in expected}
    for path in expected:
        source = root if path in {'preview.mjs', 'cp500.mjs'} else Path('tools/teavm/viewer' if path.endswith('.mjs') else 'tools/teavm/npm')
        original = Path('LICENSE') if path == 'LICENSE' else source / path
        assert archive.extractfile('package/' + path).read() == original.read_bytes(), path
print(metadata['id'], metadata['size'], 'bytes', metadata['integrity'])
