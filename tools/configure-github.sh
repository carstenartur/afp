#!/usr/bin/env bash
# Apply only project metadata and merged-branch cleanup. Never change visibility.
set -euo pipefail
repo=carstenartur/afp
gh repo edit "$repo" \
  --description "Streaming Advanced Function Presentation (AFP) parser for Java with SVG and Java2D rendering" \
  --add-topic afp,advanced-function-presentation,java,modca,ptoca,opentype,svg,java2d \
  --delete-branch-on-merge
gh repo view "$repo" --json description,repositoryTopics,deleteBranchOnMerge,visibility
