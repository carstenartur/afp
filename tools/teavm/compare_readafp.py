"""Optional comparison of the two pinned afplib samples with unmodified readAFP."""
import xml.etree.ElementTree as ET

from compare_overlay_ink import fields, mask, overlap, text_region
from readafp.parser import iter_fields
from readafp.ptoca import extract_pages
from readafp.render import page_to_svg


def compare(page, data, name, pixels):
    reference, = extract_pages(list(iter_fields(data)))
    svg = page_to_svg(reference)
    root = ET.fromstring(svg)
    scale = 72 / reference.units_per_inch
    texts = root.findall('{*}text')
    rules = [r for r in root.findall('{*}rect') if r.get('data-src')]
    actual = page.locator('main > svg').evaluate("""s => ({
        size: [s.viewBox.baseVal.width, s.viewBox.baseVal.height],
        text: Array.from(s.querySelectorAll('text'), t => [
            t.textContent, ...['x','y','font-size'].map(k=>Number(t.getAttribute(k)))]),
        rules: Array.from(s.querySelectorAll('line'), l => {
            const [x,y,x2,y2,w]=['x1','y1','x2','y2','stroke-width'].map(k=>Number(l.getAttribute(k)))
            if (y!==y2) throw Error('Expected horizontal rule')
            return [x,y-w/2,x2,y+w/2]
        })
    })""")
    assert len(texts) == len(actual['text']) == 8
    assert len(rules) == len(actual['rules']) == 4
    assert max(abs(a-b*scale) for a,b in zip(actual['size'], (reference.width,reference.height))) < .001
    positions, sizes, edges = [], set(), []
    for (text, x, y, size), other in zip(actual['text'], texts):
        assert text.strip('\u2066\u2069') == other.text
        positions.extend(abs(value-float(other.get(key))*scale) for value,key in [(x,'x'),(y,'y')])
        sizes.add((size,round(float(other.get('font-size'))*scale,3)))
    for coords, rect in zip(actual['rules'], rules):
        x,y,w,h = (float(rect.get(k))*scale for k in ('x','y','width','height'))
        edges.extend(abs(a-b) for a,b in zip(coords,(x,y,x+w,y+h)))
    assert max(positions) <= .25 and max(edges) <= .31, (max(positions), max(edges))
    assert {size for size, _ in sizes} == {24, 48}
    # Set only the CSS viewport. Preserve the reference renderer's SVG and font choices.
    page.locator('main').evaluate("""(main,svg) => {
        main.replaceChildren(document.importNode(
            new DOMParser().parseFromString(svg,'image/svg+xml').documentElement,true))
        const s=main.firstChild
        s.style.width='595.2pt'
        s.style.height='841.8pt'
    }""", svg)
    ref_pixels = page.locator('main > svg').screenshot()
    a,b = mask(pixels),mask(ref_pixels)
    assert a.size == b.size
    # Separate diagnostic pass, never used for the raw score. Both pinned
    # overlays use 300 units/inch while VFS is in 1440ths of an inch.
    page.locator('main text').evaluate_all("""nodes => nodes.forEach(t =>
        t.setAttribute('font-size', Number(t.getAttribute('font-size'))*300/1440))""")
    adjusted = mask(page.locator('main > svg').screenshot())
    print(f'{name} max anchor delta {max(positions):.3f} pt, max rule edge delta {max(edges):.3f} pt, '
          f'sizes (ours, readAFP) {sorted(sizes)}, raw ink IoU {overlap(a, b):.5f}, size-only diagnostic {overlap(a, adjusted):.5f}')
    # Identify the actual fallback used by Chromium, then vary one property at a time.
    session = page.context.new_cdp_session(page)
    try:
        session.send('DOM.enable')
        session.send('CSS.enable')
        root_id = session.send('DOM.getDocument')['root']['nodeId']
        node = session.send('DOM.querySelector', {'nodeId': root_id, 'selector': 'main text'})
        fonts = session.send('CSS.getPlatformFontsForNode', node)['fonts']
    finally:
        session.detach()
    page.evaluate("""async () => {
        const faces = Array.from(document.fonts).filter(f => f.family.includes('AFPEmbedded'))
        if (faces.length !== 1) throw Error('Expected one embedded face: '+faces.length)
        document.querySelectorAll('main text').forEach(t => t.style.fontFamily=faces[0].family)
        await document.fonts.ready
    }""")

    def text_score():
        return overlap(text_region(a), text_region(mask(page.locator('main > svg').screenshot())))

    embedded = text_score()
    page.locator('main text').evaluate_all("""nodes => nodes.forEach(t => t.style.fontKerning='none')""")
    nominal = text_score()
    # Read the absolute moves directly from the pinned PTOCA sequence, before
    # readAFP truncates 300/in coordinates to the 240/in page grid.
    ptx, = [f[9:] for tag, f in fields(data) if tag == 'd3ee9b']
    assert ptx[:2] == b'\x2b\xd3'
    moves = []
    pos = 2
    x = y = None
    while pos < len(ptx):
        length, op = ptx[pos:pos+2]
        assert length >= 2 and pos+length <= len(ptx)
        value = int.from_bytes(ptx[pos+2:pos+length], 'big')
        if op == 0xd3:
            y = value
        elif op == 0xc7:
            x = value
        elif op == 0xdb:
            moves.append([x*240/300, y*240/300])
        pos += length
    assert len(moves) == len(texts)
    for (x, y), t in zip(moves, texts):
        assert (int(x), int(y)) == (int(t.get('x')), int(t.get('y')))
    page.locator('main text').evaluate_all("""(nodes, moves) => nodes.forEach((t,i) => {
        t.setAttribute('x',moves[i][0])
        t.setAttribute('y',moves[i][1])
    })""", moves)
    exact = text_score()
    assert exact > .99, exact
    print(f"{name} text only, size corrected, fallback {[f['familyName'] for f in fonts]} "
          f"{overlap(text_region(a), text_region(adjusted)):.5f}, embedded {embedded:.5f}, "
          f"no kerning {nominal:.5f}, exact moves {exact:.5f}")
