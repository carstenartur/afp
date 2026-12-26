"""Generate FO input for a multi-page Apache FOP AFP/PDF comparison."""
from pathlib import Path
import sys

def document(count=128, dense=False):
    source = (Path(__file__).resolve().parents[1] /
              'src/test/resources/interoperability/fop-lines.fo').read_text()
    head, rest = source.split('<fo:block ')
    block, tail = rest.split('</fo:block>')
    yield head
    for i in range(count):
        # Four graphics per group, two per physical page. Vary position and color by page.
        for j in range(4):
            attrs = 'break-before="page" ' if i and not j else ''
            color = '#%02x%02x%02x' % (i+1, 80+j, 180)
            body = block.replace('#2255cc', color).replace('x="12"', f'x="{12+i%20}"')
            if dense:
                # A rotated, page-dependent polyline, exported separately to AFP and PDF.
                points = ' '.join(f'{k*.6:.1f},{(k*(i+3)+j)%26}' for k in range(300))
                graph = (f'<polyline points="{points}" transform="translate(15 70) rotate(4)" '
                         'stroke="#8844cc" stroke-width="1" fill="none"/>')
                body = body.replace('</svg>', graph+'</svg>')
            yield '<fo:block ' + attrs + body + '</fo:block>'
    yield tail

if __name__ == '__main__':
    Path(sys.argv[1]).write_text(''.join(document(dense='--dense' in sys.argv)))
