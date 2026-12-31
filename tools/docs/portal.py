"""Build the static AFP manual. Run from the repository root."""
# SPDX-License-Identifier: MIT
from html import escape
import json
import os
from pathlib import Path
import re
import shutil
import sys
from urllib.parse import unquote, urlsplit

from markdown_it import MarkdownIt

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
SITE = 'https://carstenartur.github.io/afp/'
REPO = 'https://github.com/carstenartur/afp'
REF = os.environ.get('GITHUB_SHA', 'main')
if not re.fullmatch('main|[a-f0-9]{40}', REF):
    raise ValueError('Expected a commit ID in GITHUB_SHA')
MD = MarkdownIt('commonmark', {'html': False}).enable(['table', 'strikethrough'])
# The key is also the stable, flat URL used by the viewer's contextual help.
GROUPS = {
    'Get started': {
        'index': 'Task index', 'compatibility': 'Compatibility & limits',
        'user-guide': 'Java user guide', 'cookbook': 'Java cookbook', 'npm': 'npm & TypeScript',
    },
    'Read & inspect': {
        'browser-rendering': 'Browser viewer', 'compare-viewer': 'Compare files',
        'validator': 'Validate a writer', 'field-inspection': 'Structured fields',
        'metadata-tags': 'Logical tags & indexes', 'nop-profiles': 'Private NOP data',
        'docling': 'Docling import', 'ppml': 'PPML print jobs',
        'recurring-forms': 'Recurring forms', 'resource-audit': 'Resource inventory',
    },
    'Convert & print': {
        'pdf': 'PDF & PDF/A', 'production': 'Production jobs',
        'production-sheets': 'Sheets & barcodes', 'production-ipp': 'IPP printing',
        'production-pdf': 'PDF/X & PDF/VT', 'press-check': 'Press preflight',
        'pdf0': 'Independent PDF checks', 'plates': 'CMYK separations',
    },
    'Develop': {
        'developer-guide': 'Build & test', 'npm-api': 'Browser package API',
        'document-jobs': 'Document jobs', 'document-core': 'Shared Document Core',
        'architecture': 'Architecture', 'rendering': 'Rendering contracts',
        'foca-resource-architecture': 'Fonts & code pages', 'architecture-review': 'Architecture review',
    },
    'Test reports': {
        'visual-fidelity': 'Visual fidelity', 'external-afp-corpus': 'AFP fixtures',
        'rafptor-comparison': 'Rafptor comparison', 'streaming-performance': 'Streaming',
        'rendering-performance': 'Rendering speed', 'raster-600': '600 dpi output',
    },
    'Releases & project': {
        **{p.stem: p.stem for p in sorted((ROOT / 'docs/releases').glob('*.md'), reverse=True)},
        'publication': 'Distribution', 'publication-review': 'Publication review',
        'provenance': 'Provenance', 'contributing': 'Contribute', 'security': 'Security',
        'conduct': 'Code of conduct',
    },
}
EXTRA = {
    'index': 'docs/README.md', 'docling': 'tools/docling/README.md',
    'npm-api': 'tools/teavm/npm/README.md', 'document-core': 'document-core/README.md',
    'press-check': 'tools/press-check/README.md', 'plates': 'tools/press-check/plates.md',
    'pdf0': 'tools/press-check/pdf0/README.md', 'contributing': 'CONTRIBUTING.md',
    'security': 'SECURITY.md', 'conduct': 'CODE_OF_CONDUCT.md',
}
PAGES = {key: ROOT / EXTRA.get(key, f'docs/{key}.md') for group in GROUPS.values() for key in group}
PAGES.update({p.stem: p for p in (ROOT / 'docs/releases').glob('*.md')})
URLS = {p: key + '.html' for key, p in PAGES.items()}


def plain(token):
    return ''.join(' ' if t.type == 'softbreak' else t.content for t in token.children or []
                   if t.type in ('text', 'code_inline', 'image', 'softbreak'))


def parse(path):
    tokens = MD.parse(path.read_text(encoding='utf-8'))
    headings = {}
    for i, t in enumerate(tokens):
        if t.type in ('th_open', 'td_open') and 'style' in t.attrs:
            t.attrSet('class', t.attrs.pop('style').replace('text-align:', 'align-'))
        if t.type != 'heading_open':
            continue
        title = plain(tokens[i+1])
        slug = re.sub(r'[^\w -]', '', title.lower()).replace(' ', '-')
        anchor, count = slug, 0
        while anchor in headings:
            count += 1
            anchor = f'{slug}-{count}'
        t.attrSet('id', anchor)
        headings[anchor] = (t.tag, title)
    return tokens, headings


def links(tokens):
    for t in tokens:
        for child in t.children or []:
            if child.type in ('link_open', 'image'):
                yield child, 'href' if child.type == 'link_open' else 'src'


def resolve(path, url):
    """Return repository path and fragment, or None for a remote URL."""
    if url.startswith(REPO + '/blob/main/'):
        path, url = ROOT / 'README.md', url.removeprefix(REPO + '/blob/main/')
    u = urlsplit(url)
    if u.scheme or u.netloc:
        return None
    target = (path.parent / unquote(u.path)).resolve() if u.path else path
    if not target.is_relative_to(ROOT) or not target.exists():
        raise ValueError(f'{path.relative_to(ROOT)} has a broken link to {url}')
    return target, unquote(u.fragment)


def read_pages():
    unlisted = set((ROOT / 'docs').rglob('*.md')) - URLS.keys()
    if unlisted:
        raise ValueError(f'Add new guides to GROUPS in tools/docs/portal.py: {unlisted}')
    # Also validate both repository landing pages and GitHub templates.
    paths = sorted(set(URLS) | set(ROOT.glob('*.md')) | set((ROOT / '.github').rglob('*.md')))
    pages = {p: parse(p) for p in paths}
    for path, (tokens, _) in pages.items():
        for child, attr in links(tokens):
            url = child.attrGet(attr)
            local = resolve(path, url)
            if not local:
                if url.startswith(SITE):
                    location = url[len(SITE):]
                    address = '../' + location
                    if location.startswith('docs/'):
                        address = location[5:] or 'index.html'
                    child.attrSet(attr, address)
                continue
            target, anchor = local
            if anchor and target.suffix == '.md' and anchor not in pages[target][1]:
                raise ValueError(f'{path.relative_to(ROOT)} has a missing heading in {url}')
            address = URLS.get(target)
            if not address:
                kind = 'tree' if target.is_dir() else 'blob'
                address = f'{REPO}/{kind}/{REF}/{target.relative_to(ROOT)}'
            child.attrSet(attr, address + ('#' + anchor if anchor else ''))
    return pages


def navigation(current):
    items = []
    for label, group in GROUPS.items():
        items.append(f'<h2>{escape(label)}</h2>')
        for key, name in group.items():
            state = ' aria-current="page"' if key == current else ''
            items.append(f'<a href="{key}.html"{state}>{escape(name)}</a>')
    return '\n'.join(items)


def contents(headings):
    return '\n'.join(f'<a class="{tag}" href="#{anchor}">{escape(text)}</a>'
                     for anchor, (tag, text) in headings.items() if tag in ('h2', 'h3'))


def sections(tokens, key):
    # Keep one record per heading. An exact match on a heading outranks a code example.
    section = None
    for t in tokens:
        if t.type == 'heading_open':
            if section:
                yield section
            section = [key + '.html#' + t.attrGet('id'), '', '']
        elif section and t.type in ('inline', 'fence', 'code_block'):
            if not section[1]:
                section[1] = plain(t)
            else:
                section[2] += ' ' + (plain(t) if t.type == 'inline' else t.content)
    if section:
        yield section


def build(dest):
    pages = read_pages()
    dest.mkdir(parents=True, exist_ok=True)
    for name in ['site.css', 'site.js']:
        shutil.copyfile(HERE / name, dest / name)
    template = (HERE / 'page.html').read_text(encoding='utf-8')
    cards = (HERE / 'start.html').read_text(encoding='utf-8')
    index = []
    for group, members in GROUPS.items():
        for key, name in members.items():
            path = PAGES[key]
            tokens, headings = pages[path]
            if not headings or next(iter(headings.values()))[0] != 'h1':
                raise ValueError(f'Expected a title in {path}')
            for href, heading, body in sections(tokens, key):
                index.append([href, name, heading, ' '.join(body.split())])
            article = MD.renderer.render(tokens, MD.options, {})
            article = article.replace('<table>', '<div class="scroll" tabindex="0"><table>').replace(
                '</table>', '</table></div>')
            if key == 'index':
                article = article.replace('</h1>', '</h1>' + cards, 1)
            toc = contents(headings)
            html = template.format(
                title=escape(name), category=escape(group), menu=navigation(key),
                anchors=toc, toc='<h2>On this page</h2>' + toc if toc else '',
                article=article, source=path.relative_to(ROOT), repo=REPO, ref=REF, revision=REF[:8])
            (dest / URLS[path]).write_text(html, encoding='utf-8')
    (dest / 'search.json').write_text(json.dumps(index, ensure_ascii=False), encoding='utf-8')
    print(f'Built {len(URLS)} guides and indexed {len(index)} sections in {dest}')


if __name__ == '__main__':
    build(Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'target/manual')
