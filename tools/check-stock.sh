#!/usr/bin/env bash
# Run from the repository root after compiling AFP. Pass FOP and AFP classpaths.
set -euo pipefail
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
for format in afp pdf; do
  java -cp "$1" org.apache.fop.cli.Main -fo src/test/resources/interoperability/fop-stock.fo "-$format" "$work/test.$format"
done
pdftoppm -r 72 -png "$work/test.pdf" "$work/ref"
java -cp "$2" tools/StockCheck.java "$work"
if [[ -n ${3:-} ]]; then
  java -cp "$3:$2" afp-imageio/integration/FopCheck.java "$work/test.afp"
fi
