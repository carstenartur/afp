"""Extract the ES module loader from the same TeaVM distribution as the compiler."""
import glob
import os
from pathlib import Path
from zipfile import ZipFile

entries = Path('target/preview.cp').read_text().strip().split(os.pathsep)
jars = [Path(jar) for entry in entries for jar in glob.glob(entry)
        if Path(jar).match('teavm-core-*.jar')]
core, = jars
with ZipFile(core) as archive:
    loader = archive.read('org/teavm/backend/wasm/wasm-gc-module-runtime.js')
Path('target/viewer/preview-runtime.mjs').write_bytes(loader)
