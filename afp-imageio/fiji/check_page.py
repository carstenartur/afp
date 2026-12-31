# SPDX-License-Identifier: MIT
"""Exercise the directory URL and its downloads over loopback before deployment."""
from functools import partial
import gzip
from io import BytesIO
from zipfile import ZipFile
from html.parser import HTMLParser
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import sys
from threading import Thread
from urllib.request import urlopen
import xml.etree.ElementTree as ET


class Page(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = set()
        self.fields = {}

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if tag in ('a', 'img'):
            self.links.add(values['src' if tag == 'img' else 'href'])
        if 'id' in values:
            self.fields[values['id']] = values


def check(base):
    def read(path):
        with urlopen(base + path, timeout=15) as response:
            data = response.read()
            if response.status != 200 or not data:
                raise ValueError(path)
            return data

    html = read('')
    if html != read('index.html'):
        raise ValueError('Missing directory index')
    page = Page()
    page.feed(html.decode())
    if page.fields['url']['value'] != 'https://carstenartur.github.io/afp/fiji/afp/' or 'copy' not in page.fields:
        raise ValueError('Missing update site URL or copy control')
    jar = 'AFP_ImageIO.jar'
    expected = {jar, 'db.xml.gz', 'measure.ijm', 'sheets.afp', 'page-2.png',
                'https://carstenartur.github.io/afp/docs/imageio.html', 'https://github.com/carstenartur/afp'}
    if page.links != expected or b'<img src="page-2.png"' not in html:
        raise ValueError(page.links ^ expected)
    files = {path: read(path) for path in expected if not path.startswith('https://')}
    if not files['page-2.png'].startswith(b'\x89PNG\r\n\x1a\n'):
        raise ValueError('Missing PNG preview')
    record = ET.fromstring(gzip.decompress(files['db.xml.gz'])).find('plugin/version')
    stamp = record.attrib['timestamp']
    if files[jar] != read(f'plugins/{jar}-{stamp}'):
        raise ValueError('Stale manual download')
    with ZipFile(BytesIO(files[jar])) as archive:
        props = archive.read('META-INF/maven/io.github.carstenartur/afp-imageio/pom.properties')
        version = next(line[8:] for line in props.splitlines() if line.startswith(b'version='))
    if (f'{stamp[:4]}-{stamp[4:6]}-{stamp[6:8]}' not in html.decode()
            or not version or b'Plugin ' + version not in html):
        raise ValueError('Missing publication metadata')


if __name__ == '__main__':
    handler = partial(SimpleHTTPRequestHandler, directory=Path(sys.argv[1]))
    with ThreadingHTTPServer(('127.0.0.1', 0), handler) as server:
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            check(f'http://127.0.0.1:{server.server_port}/')
        finally:
            server.shutdown()
