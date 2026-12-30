#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Run from the repository root with absolute FOP classpath and AFP classpath.
set -euo pipefail
if [[ $# != 2 ]]; then
  echo "Usage: $0 FOP_CLASSPATH AFP_CLASSPATH" >&2
  exit 2
fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fixtures=src/test/resources/interoperability
cp tools/compatibility/{card,chart}.fo "$fixtures/fop-color.xconf" "$work/"
python3 "$fixtures/generate-reference-pattern.py" "$work/pattern.png"
(
  cd "$work"
  # A separate diagnostic requests a stretched image in the lower left.
  sed -e 's/width="54pt" height="36pt"/width="48pt" height="96pt"/' \
      -e 's/content-width="54pt" content-height="36pt"/scaling="non-uniform" content-width="48pt" content-height="96pt"/' \
      card.fo > stretch.fo
  for job in card chart stretch; do
    java -cp "$1" org.apache.fop.cli.Main -c fop-color.xconf -fo "$job.fo" -afp "$job.afp"
    java -cp "$1" org.apache.fop.cli.Main -fo "$job.fo" -pdf "$job.pdf"
    pdftoppm -r 72 -png "$job.pdf" "$job"
  done
)
java -cp "$2" tools/compatibility/VisualCheck.java "$work"
