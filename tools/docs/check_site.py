"""Check rendered links and search destinations, including every viewer help link."""
# SPDX-License-Identifier: MIT
from html.parser import HTMLParser
import json
from pathlib import Path
import sys
from urllib.parse import unquote, urlsplit

class Links(HTMLParser):
    def __init__(self, path):
        super().__init__()
        self.ids = set()
        self.urls = []
        self.feed(path.read_text(encoding='utf-8'))
        self.close()

    def handle_starttag(self, tag, attrs):
        for name, value in attrs:
            if name == 'id':
                assert value not in self.ids, f'Duplicate ID {value}'
                self.ids.add(value)
            if name in ('href', 'src') and value:
                self.urls.append(value)


def check(directory):
    docs = directory.resolve()
    site = docs.parent
    full = (site / 'viewer.html').is_file()
    paths = list(docs.glob('*.html'))
    if full:
        paths.extend([site / 'index.html', site / 'viewer.html'])
    pages = {p: Links(p) for p in paths}
    home = docs / 'index.html'
    indexed = json.loads((docs / 'search.json').read_text(encoding='utf-8'))
    assert {u.split('#')[0] for u, *_ in indexed} == {p.name for p in docs.glob('*.html')}
    pages[home].urls.extend(u for u, *_ in indexed)
    count = 0
    for p, page in pages.items():
        for url in page.urls:
            u = urlsplit(url)
            if u.scheme or u.netloc:
                continue
            target = (p.parent / unquote(u.path)).resolve() if u.path else p
            assert target.is_relative_to(site), (p, url)
            if not full and not target.is_relative_to(docs):
                continue  # Java-only build without a gallery.
            if target.is_dir():
                target /= 'index.html'
            assert target.is_file(), (p, url)
            if u.fragment:
                assert target in pages and unquote(u.fragment) in pages[target].ids, (p, url)
            count += 1
    print(f'Checked {count} local destinations on {len(pages)} HTML pages, including search results')


if __name__ == '__main__':
    check(Path(sys.argv[1]))
