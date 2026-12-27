"""Compare the standalone source copies before building the joint reactor."""
from pathlib import Path
import sys

def sources(root):
    folder = root / 'document-core/src/main/java'
    files = {path.relative_to(folder): path.read_bytes() for path in folder.rglob('*.java')}
    if not files:
        raise SystemExit(f'No shared Java sources under {folder}')
    return files

afp = sources(Path(__file__).resolve().parents[1])
ps = sources(Path(sys.argv[1]))
different = [path for path in sorted(afp.keys() | ps.keys()) if afp.get(path) != ps.get(path)]
if different:
    raise SystemExit('Shared sources differ\n' + '\n'.join(map(str, different)))
print(f'{len(afp)} identical Java files')
