"""Generate FO input for a multi-page Apache FOP AFP/PDF comparison."""
from pathlib import Path
import argparse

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
            color = '#%02x%02x%02x' % (1+i%255, 80+j, 180+(i//255)%76)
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
    parser = argparse.ArgumentParser()
    parser.add_argument('output', type=Path)
    parser.add_argument('--dense', action='store_true')
    parser.add_argument('--pages', type=int, default=256)
    args = parser.parse_args()
    if not 2 <= args.pages <= 100000 or args.pages % 2:
        parser.error('expected an even page count between 2 and 100000')
    with args.output.open('w') as stream:
        stream.writelines(document(args.pages//2, args.dense))
