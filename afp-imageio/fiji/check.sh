#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Run from the repository root under Xvfb with Java 21 and a disposable Fiji.
set -euo pipefail
app=$(realpath "$1")
site=$(realpath -m "$2")
python3 afp-imageio/fiji/site.py "$app" "$site"
bash afp-imageio/integration/fiji.sh "$app"
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
jar="$app/plugins/AFP_ImageIO.jar"
java -Djava.awt.headless=true -cp "$jar" examples/ImageIOPages.java "$temp/demo"
cp "$temp/demo/sheets.afp" "$temp/demo/page-2.png" afp-imageio/fiji/measure.ijm "$site/"
ij=("$app"/jars/ij-[0-9]*.jar)
java -Dplugins.dir="$app" -cp "${ij[0]}:$jar" afp-imageio/fiji/CheckMeasurement.java "$site/measure.ijm" "$site/sheets.afp"
python3 afp-imageio/fiji/landing.py "$site"
python3 afp-imageio/fiji/check_page.py "$site"
