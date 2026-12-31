# SPDX-License-Identifier: MIT
"""Resolve the portable runtime for TeaVM and independent JVM colour checks."""
import functools
import os
from pathlib import Path
import subprocess


@functools.lru_cache(maxsize=1)
def portable():
    path = Path('target/portable.cp').resolve()
    subprocess.run([
        'mvn', '-B', '-ntp', 'org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath',
        '-DincludeGroupIds=io.github.carstenartur',
        '-DincludeArtifactIds=document-core,document-render,document-svg,document-pdf,document-analysis,document-print',
        '-Dmdep.outputFile=' + str(path)
    ], check=True)
    return path.read_text(encoding='utf-8').strip()


def with_portable(classes):
    return str(classes) + os.pathsep + portable()


if __name__ == '__main__':
    portable()
