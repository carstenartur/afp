# SPDX-License-Identifier: MIT
"""Build a browser entry point from the updater's current payload."""
from datetime import datetime
import gzip
from html import escape
from pathlib import Path
import re
import shutil
from string import Template
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

URL = 'https://carstenartur.github.io/afp/fiji/afp/'
JAR = 'AFP_ImageIO.jar'


def build(site):
    with gzip.open(site / 'db.xml.gz') as stream:
        record = ET.parse(stream).find(f"plugin[@filename='plugins/{JAR}']/version")
    stamp = record.attrib['timestamp']
    date = datetime.strptime(stamp, '%Y%m%d%H%M%S')
    payload = site / 'plugins' / f'{JAR}-{stamp}'
    if payload.stat().st_size != int(record.attrib['filesize']):
        raise ValueError('Incorrect download size')
    with ZipFile(payload) as archive:
        props = archive.read('META-INF/maven/io.github.carstenartur/afp-imageio/pom.properties')
        version = re.search(rb'(?m)^version=(.+)$', props)[1].decode().strip()
    # Keep the timestamped updater file intact and offer a usable filename to browsers.
    shutil.copyfile(payload, site / JAR)
    template = Template(Path(__file__).with_name('index.html.in').read_text(encoding='utf-8'))
    html = template.substitute(url=URL, jar=JAR, version=escape(version),
                               date=date.isoformat(sep=' '))
    (site / 'index.html').write_text(html, encoding='utf-8')


if __name__ == '__main__':
    build(Path(sys.argv[1]))
