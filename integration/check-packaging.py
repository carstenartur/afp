#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Check the thin runtime and exercise PPML without format decoders."""
from pathlib import Path
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile


def require(condition, reason):
    if not condition:
        raise SystemExit(reason)


def binary(folder):
    pom = ET.parse(Path(folder) / 'pom.xml')
    name, version = (pom.findtext('{*}' + k) for k in ('artifactId', 'version'))
    return Path(folder) / 'target' / f'{name}-{version}.jar'


def main():
    pom = ET.parse('pom.xml')
    version = pom.findtext('{*}properties/{*}document.version')
    require(version, 'Missing document.version')
    for folder in ('pcl-input', 'pdf-input', 'ppml'):
        pin = ET.parse(Path(folder) / 'pom.xml').findtext('{*}properties/{*}document.version')
        require(pin == version, f'Inconsistent Document Core BOM in {folder}')
        with zipfile.ZipFile(binary(folder)) as archive:
            require(archive.read('META-INF/LICENSE') == Path('LICENSE').read_bytes(), f'MIT notice in {folder}')
    runtime = Path('target/classpath.txt').read_text(encoding='utf-8').strip().split(os.pathsep)
    modules = {}
    owners = {}
    library = binary('.')
    plugin = binary('afp-imageio')
    ppml = binary('ppml')
    for jar in [library, plugin, ppml, *map(Path, runtime)]:
        shared = jar.name.startswith('document-')
        if shared:
            suffix = '-' + version + '.jar'
            require(jar.name.endswith(suffix), f'Unexpected shared version in {jar}')
            modules[jar.name.removesuffix(suffix)] = jar
        if not shared and jar not in (library, plugin, ppml):
            continue
        with zipfile.ZipFile(jar) as archive:
            require(archive.read('META-INF/LICENSE') == Path('LICENSE').read_bytes(), f'MIT notice in {jar}')
            for name in archive.namelist():
                if name.endswith('.class'):
                    require(name not in owners, f'Duplicate {name} in {jar} and {owners.get(name)}')
                    owners[name] = jar
                    require(shared == name.startswith('io/github/carstenartur/document/'),
                            f'Wrong class owner for {name} in {jar}')
            if jar == library:
                service = 'META-INF/services/io.github.carstenartur.document.spi.DocumentInput'
                require(archive.read(service).strip() == b'io.github.carstenartur.afp.AfpPrintInput',
                        'Missing AFP input service')
    # Exercise just the bitmap path with the Java desktop runtime. No interpreter,
    # PDF library or network transport is allowed to hide an accidental dependency.
    cp = os.pathsep.join(map(str, [ppml, modules['document-core'], modules['document-render']]))
    with tempfile.TemporaryDirectory() as out:
        subprocess.run(['javac', '-proc:none', '-Xlint:all', '-Werror', '-cp', cp, '-d', out,
                        'ppml/examples/BitmapOnly.java'], check=True)
        subprocess.run(['java', '-Djava.awt.headless=true', '-cp', out + os.pathsep + cp,
                        'BitmapOnly'], check=True)
    print(f'Verified {len(owners)} classes and {len(modules)} shared JARs for {version}')


if __name__ == '__main__':
    main()
