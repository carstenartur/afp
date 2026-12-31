#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# From the repository root, after verify and dependency:build-classpath.
set -euo pipefail
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jarfile=(afp-imageio/target/afp-imageio-*.jar)
lib=(target/afp-*.jar)
test "${#jarfile[@]}" = 1 && test "${#lib[@]}" = 1
jar tf "${jarfile[0]}" > "$out/entries"
for entry in META-INF/LICENSE META-INF/services/javax.imageio.spi.ImageReaderSpi META-INF/services/javax.imageio.spi.ImageWriterSpi plugins.config; do
    grep -Fx "$entry" "$out/entries"
done
cp="${jarfile[0]}:${lib[0]}:$(cat target/classpath.txt)"
javac -Xlint:all -Werror -cp "$cp" -d "$out" examples/ImageIOPages.java afp-imageio/integration/HighResolution.java
java -Djava.awt.headless=true -cp "$out:$cp" ImageIOPages "$out/run"
java -Djava.awt.headless=true -Xmx64m -cp "$out:$cp" HighResolution
