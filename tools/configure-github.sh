#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Update only the public About section. Preserve repository policies and existing topics.
set -euo pipefail
repo=carstenartur/afp
gh repo edit "$repo" \
  --description "Open-source AFP and PPML toolkit for Java and the browser. Parse, validate, render, compare and convert print streams. SVG, PDF, PDF/A, experimental PDF/X and PDF/VT, PCL and variable data printing. Local WebAssembly viewer." \
  --homepage "https://carstenartur.github.io/afp/" \
  --add-topic afp,advanced-function-presentation,java,modca,ptoca,opentype,svg,java2d \
  --add-topic ppml,variable-data-printing,pdf,pdf-a,pdf-x,pdf-vt,pcl,webassembly,teavm,print-production,document-rendering,icc
gh repo view "$repo" --json description,homepageUrl,repositoryTopics,visibility
