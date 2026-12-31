#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Run after packaging both projects and generating their runtime class paths.
# Use a trusted Fiji root, or an ImageJ 1.x ij.jar. Both stay untouched.
#   xvfb-run -a bash check-fiji-pair.sh ../JavaPostScript /path/to/Fiji.app
#   bash check-fiji-pair.sh ../JavaPostScript /path/to/ij.jar --headless
# Only run trusted builds. This executes the synthetic PostScript fixture.
set -euo pipefail
if [[ $# -lt 2 || $# -gt 3 || ( $# == 3 && $3 != --headless ) ]]; then
    echo "Usage: $0 JavaPostScript Fiji-directory-or-ij.jar [--headless]" >&2
    exit 2
fi
ps=$(cd "$1" && pwd)
afp=$(cd "$(dirname "$0")/../.." && pwd)
fixture="$ps/java-postscript-imageio/integration"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
app=$tmp/host
mkdir -p "$app"/{plugins,jars} "$tmp"/{classes,home}
afpTest=ImageJMenus
psTest=MenuTest
tests=("$afp/afp-imageio/integration/ImageJMenus.java" "$fixture/MenuTest.java")
if [[ -d $2 ]]; then
    # Copy only host libraries and plugins, excluding launchers, updates and JDKs.
    cp -RL "$2/jars/." "$app/jars/"
    cp -RL "$2/plugins/." "$app/plugins/"
    afpTest=FijiMenus
    psTest=FijiTest
    tests+=("$afp/afp-imageio/integration/FijiMenus.java" "$fixture/FijiTest.java")
else
    cp "$2" "$app/jars/ij.jar"
fi

python3 - "$afp" "$ps" "$app" <<'PY'
import os
from pathlib import Path
import shutil
import sys
import zipfile

afp, ps, host = map(Path, sys.argv[1:])
def binary(folder, name):
    candidates = [p for p in (folder / 'target').glob(name + '-[0-9]*.jar')
                  if not p.name.endswith(('-standalone.jar','-sources.jar','-javadoc.jar','-tests.jar'))]
    if len(candidates) != 1:
        raise SystemExit(f'Expected a thin {name} JAR in {folder}, got {candidates}')
    return candidates[0]

for path in host.rglob('*.jar'):
    with zipfile.ZipFile(path) as archive:
        if any(n.startswith('io/github/carstenartur/') for n in archive.namelist()):
            raise SystemExit(f'Choose a clean host, existing plugin in {path.name}')

for root, name, installed in ((afp, 'afp', 'AFP_ImageIO.jar'),
                              (ps, 'java-postscript', 'JavaPostScript_ImageIO.jar')):
    plugin = name + '-imageio'
    shutil.copyfile(binary(root / plugin, plugin), host / 'plugins' / installed)
    deps = root / 'target/classpath.txt'
    if not deps.is_file():
        deps = root / 'target/core.cp'
    for jar in [binary(root, name), *map(Path, deps.read_text().strip().split(os.pathsep))]:
        dest = host / 'jars' / jar.name
        if not dest.exists():
            shutil.copyfile(jar, dest)
        elif dest.read_bytes() != jar.read_bytes():
            raise SystemExit(f'Conflicting libraries: {jar.name}')
PY

cd "$app"
cp="$tmp/classes:jars/*:jars/linux64/*:plugins/*"
run=(java -Xmx768m -Duser.home="$tmp/home" -Dij.dir="$app" -Dplugins.dir="$app"
     -Dimagej.dir="$app" -Dscijava.log.level=warn -cp "$cp"
     --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED)
if [[ ${3-} == --headless ]]; then
    cat > "$tmp/Pair.java" <<'JAVA'
import io.github.carstenartur.afp.imagej.AfpExporter;
import io.github.carstenartur.afp.imagej.AfpImporter;
import io.github.carstenartur.postscript.imageio.PostScriptImporter;
import java.nio.file.Path;

class Pair {
    public static void main(String[] args) throws Exception {
        var input = PostScriptImporter.open(Path.of(args[0]), 144);
        var output = Path.of("stack.afp");
        AfpExporter.write(input, output, 144);
        var stack = AfpImporter.open(output, 144);
        if (stack.getStackSize() != 2 || stack.getWidth() != 144 || stack.getHeight() != 72
                || stack.getCalibration().pixelWidth != 1.0 / 144
                || stack.getCalibration().pixelHeight != 1.0 / 144)
            throw new AssertionError("Unexpected AFP stack or calibration");
        for (int page = 1; page <= 2; page++) {
            var a = input.getStack().getProcessor(page);
            var b = stack.getStack().getProcessor(page);
            if ((b.getPixel(10,10) & 0xffffff) != (page == 1 ? 0xff0000 : 0x0000ff))
                throw new AssertionError("Unexpected colour");
            for (int y = 0; y < 72; y++) for (int x = 0; x < 144; x++)
                if (a.getPixel(x,y) != b.getPixel(x,y)) throw new AssertionError("Changed pixel");
        }
        System.out.println("ImageJ " + ij.IJ.getVersion() + " PostScript to AFP stack passed");
    }
}
JAVA
    javac -proc:none -cp "$cp" -d "$tmp/classes" "$tmp/Pair.java"
    cli=Pair
    if [[ $afpTest == FijiMenus ]]; then
        cat > "$tmp/FijiPair.java" <<'JAVA'
class FijiPair {
    public static void main(String[] args) throws Exception {
        net.imagej.patcher.LegacyInjector.preinit();
        var host = new net.imagej.ImageJ();
        try {
            System.out.println("Fiji ImageJ2 " + host.getVersion());
            Pair.main(args);
        } finally {
            host.context().dispose();
        }
    }
}
JAVA
        javac -proc:none -cp "$cp" -d "$tmp/classes" "$tmp/FijiPair.java"
        cli=FijiPair
    fi
    timeout 150s "${run[@]}" -Djava.awt.headless=true "$cli" "$fixture/pages.ps"
else
    javac -proc:none -cp "$cp" -d "$tmp/classes" "${tests[@]}"
    timeout 150s "${run[@]}" "$afpTest"
    timeout 150s "${run[@]}" "$psTest" "$fixture/pages.ps"
fi
