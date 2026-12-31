#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Run against an installed, trusted Fiji distribution with AFP and a display.
set -euo pipefail
app=$(cd "${1:?Supply the Fiji installation directory}" && pwd)
fixture=$(cd "$(dirname "$0")" && pwd)
test -s "$app/plugins/AFP_ImageIO.jar"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/home"
cd "$app"
cp="$tmp:jars/*:jars/linux64/*:plugins/*"
javac -proc:none -cp "$cp" -d "$tmp" "$fixture/ImageJMenus.java" "$fixture/FijiMenus.java"
java --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED \
  -Duser.home="$tmp/home" -Dij.dir="$app" -Dplugins.dir="$app" -Dimagej.dir="$app" \
  -cp "$cp" FijiMenus
