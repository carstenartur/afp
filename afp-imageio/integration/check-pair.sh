#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Run from AFP after building both projects and the external writer. Supply a
# trusted JavaPostScript checkout or directory of runtime JARs, and the example.
set -euo pipefail
if [[ $# != 2 ]]; then
    echo "Usage: $0 JavaPostScript-or-jar-dir document-core/examples/external-writer" >&2
    exit 2
fi
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
python3 - "$1" "$2" "$out" <<'PY'
from pathlib import Path
import os
import sys
import zipfile
import xml.etree.ElementTree as ET

version = ET.parse('pom.xml').findtext('{*}properties/{*}document.version')

ps, example, out = map(Path, sys.argv[1:])
def require(value, message):
    if not value:
        raise SystemExit(message)

def one(folder, name):
    matches = list(folder.glob(name + '-[0-9]*.jar'))
    matches = [p for p in matches if not p.name.endswith(('-sources.jar', '-javadoc.jar', '-tests.jar', '-standalone.jar'))]
    require(len(matches) == 1, f'Expected one {name} binary in {folder}, got {matches}')
    return matches[0].resolve()

def project(root, name, plugin):
    jars = [one(root / plugin / 'target', plugin), one(root / 'target', name)]
    deps = root / 'target/classpath.txt'
    if not deps.exists():
        deps = root / 'target/core.cp'
    return jars + [Path(path).resolve() for path in deps.read_text().strip().split(os.pathsep) if path]

afp = project(Path('.'), 'afp', 'afp-imageio')
if (ps / 'java-postscript-imageio').is_dir():
    post = project(ps, 'java-postscript', 'java-postscript-imageio')
else:
    post = [one(ps, 'java-postscript-imageio'), one(ps, 'java-postscript')]
    post.extend(p.resolve() for p in sorted(ps.glob('*.jar')))
writer = one(example / 'target', 'external-writer')
classes, services = {}, {}
group = 'io.github.carstenartur.'
for jar in dict.fromkeys(afp + post + [writer]):
    with zipfile.ZipFile(jar) as archive:
        for name in archive.namelist():
            if name.startswith(('io/github/carstenartur/', 'com/example/summary/')) and name.endswith('.class'):
                cls = name[:-6].replace('/', '.')
                require(cls not in classes, f'Duplicate {cls}: {classes.get(cls)}, {jar}')
                classes[cls] = jar
                if cls.startswith(group + 'document.'):
                    require(jar.match(f'document-*-{version}.jar'), f'Embedded or stale {cls} in {jar}')
            if name.startswith('META-INF/services/') and not name.endswith('/'):
                for line in archive.read(name).decode().splitlines():
                    cls = line.partition('#')[0].strip()
                    if not cls.startswith((group, 'com.example.summary.')):
                        continue
                    key = (name.split('/')[-1], cls)
                    require(key not in services, f'Duplicate service {key} in {jar}')
                    services[key] = jar

for (_, provider), jar in services.items():
    require(classes.get(provider) == jar, f'Provider missing or owned by another JAR: {provider} in {jar}')
reader = 'javax.imageio.spi.ImageReaderSpi'
input_spi = group + 'document.spi.DocumentInput'
for spi, provider, jar in (
    (reader, 'afp.imageio.AfpImageReaderSpi', afp[0]),
    (reader, 'afp.imageio.IocaImageReaderSpi', afp[0]),
    ('javax.imageio.spi.ImageWriterSpi', 'afp.imageio.AfpImageWriterSpi', afp[0]),
    (reader, 'postscript.imageio.PostScriptReaderSpi', post[0]),
    (input_spi, 'afp.AfpPrintInput', afp[1]),
    (input_spi, 'postscript.render.PostScriptInput', post[1])):
    require(services.get((spi, group + provider)) == jar, f'Missing {provider} in {jar}')
for plugin, package in ((afp[0], 'afp'), (post[0], 'postscript')):
    require(all(cls.startswith((group + package + '.imageio.', group + package + '.imagej.')) for cls, owner in classes.items()
                if owner == plugin), f'Embedded engine in {plugin}')
for order, jars in (('afp', afp + post), ('ps', post + afp)):
    (out / order).write_text(os.pathsep.join(map(str, dict.fromkeys(jars))))
(out / 'writer').write_text(str(writer))
PY

javac -Xlint:all -Werror -cp "$(cat "$out/afp")" -d "$out" \
    afp-imageio/integration/PostScriptCheck.java examples/ImageIOPages.java integration/PrintInputs.java
printf '%s\n' '%!PS-Adobe-3.0' '1 0 0 setrgbcolor 0 0 36 36 rectfill showpage' > "$out/page.ps"
for order in afp ps; do
    cp="$out:$(cat "$out/$order")"
    java -Djava.awt.headless=true -cp "$cp" PostScriptCheck
    java -Djava.awt.headless=true -cp "$cp" PrintInputs
    java -Djava.awt.headless=true -cp "$cp" ImageIOPages "$out/run-$order"
    check=(java -Djava.awt.headless=true -cp "$cp:$(cat "$out/writer")" com.example.summary.Check)
    if "${check[@]}" ps "$out/page.ps" 36 36 > "$out/denied" 2>&1; then
        echo 'PostScript was accepted without explicit authorization' >&2
        exit 1
    fi
    grep -q 'No permitted compatible provider for ps' "$out/denied"
    "${check[@]}" --allow-code afp "$out/run-$order/sheets.afp" 144 72 ps "$out/page.ps" 36 36 > "$out/result"
    grep -Fx 'pages=2' "$out/result"
    grep -Fx 'pages=1' "$out/result"
done
