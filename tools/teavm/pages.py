"""Stage the public gallery under /afp/ without test fixtures or local tools."""
from pathlib import Path
import shutil
import subprocess
import sys

source = Path('target/viewer')
site = Path('target/site/afp')
site.mkdir(parents=True,exist_ok=False)
for name in ['index.mjs', 'ppml.mjs', 'demo.mjs','viewer.mjs', 'inspector.mjs', 'validator.mjs', 'fields.mjs', 'outline.mjs', 'outline-worker.mjs', 'outline-model.mjs', 'text-search.mjs', 'compare.mjs', 'extract.mjs', 'nop-profile.mjs','worker.mjs','preview.mjs','preview-runtime.mjs','preview.wasm','fonts.mjs',
             'colr.mjs','direction.mjs','cp500.mjs','vector.mjs','portable.mjs',
             'icc.mjs','icc.wasm','fonts.wasm','LICENSE','NOTICE']:
    shutil.copyfile(source/name,site/name)
shutil.copytree(source/'licenses',site/'licenses')
(site/'samples').mkdir()
for sample in ('reise','stadt','meer'):
    for ext in ('.png','.afp'):
        name = 'samples/'+sample+ext
        shutil.copyfile(source/name,site/name)

for name in ['demo.css', 'samples/muster.png', 'samples/muster.zip']:
    shutil.copyfile(source/name, site/name)

# The downloadable bundle keeps its original filenames and local entry point.
for public, local in [('index.html', 'demo.html'), ('viewer.html', 'index.html')]:
    page = (source/local).read_text(encoding='utf-8')
    page = page.replace('./index.html', './viewer.html').replace('./demo.html', './index.html')
    page = page.replace('https://carstenartur.github.io/afp/docs/', './docs/')
    (site/public).write_text(page, encoding='utf-8')
subprocess.run([sys.executable, 'tools/docs/portal.py', site/'docs'], check=True)
