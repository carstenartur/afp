#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
mvn -B generate-sources
python3 tools/teavm/core_classpath.py
mvn -B -f tools/teavm/pom.xml org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -Dmdep.outputFile="$PWD/target/preview.cp"
cp="$(cat target/preview.cp):$(cat target/portable.cp)"
classes=target/preview-classes
out=target/viewer
mkdir -p "$classes" "$out"
# Compile only reachable Java sources. Neither java.desktop nor native font bindings are available.
javac --release 21 --limit-modules java.base -proc:none -d "$classes" -cp "$cp" \
    -sourcepath src/main/java:target/generated-sources/antlr4 tools/teavm/Preview.java tools/teavm/Png.java tools/teavm/Reference.java tools/teavm/BarcodeCharsets.java \
    $(find target/generated-sources/antlr4 -name '*.java')
mkdir -p "$classes/META-INF/services"
printf '%s\n' BarcodeCharsets > "$classes/META-INF/services/org.teavm.vm.spi.TeaVMPlugin"
java -cp "$classes:$cp" org.teavm.cli.TeaVMRunner --js-module-type es2015 -m -d "$out" -f preview.mjs Preview
java -cp "$classes:$cp" org.teavm.cli.TeaVMRunner -t wasm-gc -m -d "$out" -f preview.wasm Preview
python3 tools/teavm/runtime.py
cp tools/teavm/viewer/* "$out/"
python3 -c 'import json; print("export default",json.dumps(bytes(range(256)).decode("cp500")))' > "$out/cp500.mjs"
cp -R tools/teavm/npm/. "$out/"
cp LICENSE "$out/"
python3 tools/teavm/direction.py > "$out/direction.mjs"
bash tools/teavm/fonts.sh
bash tools/teavm/icc.sh
python3 tools/teavm/samples.py
# Keep the gallery generator and its desktop graphics out of the TeaVM and npm bundles.
javac -proc:none -Xlint:all -Werror -sourcepath ppml/src/main/java -d target/gallery-classes tools/teavm/PpmlSample.java
java -Djava.awt.headless=true -cp target/gallery-classes PpmlSample "$out/samples"
cp tools/teavm/start_demo.py "$out/"
