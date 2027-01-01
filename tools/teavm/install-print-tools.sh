#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Ubuntu runners for the browser checks and the coordinated release.
set -euo pipefail

# Keep the runner's suites and signing keys when switching Ubuntu mirrors.
apt_options=(-o Acquire::http::Timeout=15 -o Acquire::https::Timeout=15 -o Acquire::Retries=1)
sources=/etc/apt/sources.list.d/ubuntu.sources
if [[ -s "$sources" ]]; then
  sed -E 's#https?://azure\.archive\.ubuntu\.com/#https://archive.ubuntu.com/#g' \
    "$sources" > "$RUNNER_TEMP/print.sources"
  apt_options+=(-o "Dir::Etc::sourcelist=$RUNNER_TEMP/print.sources" -o Dir::Etc::sourceparts=-)
fi
sudo apt-get "${apt_options[@]}" update --error-on=any
sudo apt-get "${apt_options[@]}" install -y --no-install-recommends \
  fonts-dejavu-core fonts-urw-base35 inkscape librsvg2-bin poppler-utils

for tool in pdftotext pdftoppm inkscape rsvg-convert; do
  command -v "$tool" || { echo "Missing print test tool: $tool" >&2; exit 1; }
done
