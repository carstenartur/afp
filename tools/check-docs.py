"""Check repository links and extract every complete Java class from the guides."""
# SPDX-License-Identifier: MIT
import re
import sys

sys.dont_write_bytecode = True
from docs.portal import ROOT, read_pages

out = ROOT / 'target/doc-examples'
out.mkdir(parents=True, exist_ok=True)
for old in out.glob('*.java'):
    old.unlink()
classes = set()
archive = None
for path, (tokens, _) in read_pages().items():
    for t in tokens:
        if t.type != 'fence':
            continue
        if t.info == 'properties' and path.name == 'nop-profiles.md' and archive is None:
            archive = t.content
        if t.info != 'java':
            continue
        match = re.search(r'^(?:public )?(?:final )?class (\w+)\b', t.content, re.M)
        if not match:
            continue  # Fragments that require caller-supplied variables.
        name = match[1]
        if name in classes:
            sys.exit(f'Duplicate Java example {name} in {path}')
        classes.add(name)
        (out / f'{name}.java').write_text(t.content, encoding='utf-8')
runner = (ROOT / 'tools/docs/CheckExamples.java').read_text(encoding='utf-8')
missing = sorted(name for name in classes if not re.search(r'\b' + name + r'\.', runner))
if missing:
    sys.exit(f'Add new examples to CheckExamples.java: {missing}')
if len(classes) < 10 or not archive:
    sys.exit('Missing complete Java examples or NOP profile')
(out / 'archive.properties').write_text(archive, encoding='utf-8')
print(f'Validated local links. Extracted {len(classes)} Java classes and one NOP profile.')
