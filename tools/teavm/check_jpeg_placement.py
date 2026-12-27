"""Measure whole-point placement separately from sampling on image-only xAFP pages."""
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from PIL import Image
from playwright.sync_api import sync_playwright
from check_large_graphics import java, sources
from check_xafp import ink, overlap, references


def compare(pw,url,source,tmp,expected):
    assert sha256(source.read_bytes()).hexdigest()==sources[source.name][1]
    folder=source.parent/source.stem/'baseline'
    refs=[folder/f'{source.stem}-{n}.jpg' for n in range(1,16)]
    assert sha256(b''.join(p.read_bytes() for p in refs)).hexdigest()==references[source.name][1]
    rows=[tuple(map(int,r.split())) for r in java('XafpJpegs',source,tmp,options=['-Xmx256m']).splitlines()]
    assert [r[0] for r in rows]==expected
    # Finish the JVM pass before starting Chromium on memory-constrained hosts.
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    try:
        page=browser.new_page(viewport={'width':2000,'height':2850})
        page.goto(url)
        compare_browser(page,source,tmp,refs,rows)
    finally:
        browser.close()


def compare_browser(page,source,tmp,refs,rows):
    page.set_content('<style>body{margin:0}svg{display:block}</style><input hidden type=file><main></main>')
    page.locator('input').set_input_files(source)
    for mode in ('false','true'):
        page.evaluate("""async rounded=>{
            const {openAfp}=await import('/index.mjs')
            window.doc=await openAfp(document.querySelector('input').files[0],
                {sharedPhotos:true,wholePointJpegs:rounded})
        }""",mode=='true')
        for n,w,h,count in rows:
            assert page.evaluate("""async ([n,w,h])=>{
                const svg=await doc.page(n)
                svg.style.width=w+'px'
                svg.style.height=h+'px'
                document.querySelector('main').replaceChildren(svg)
                return svg.querySelectorAll('image').length
            }""",[n,w,h])==count
            svg=page.locator('main > svg')
            svg.screenshot(path=tmp/f'web-{n}-{mode}.png')
            svg.evaluate("node=>node.style.imageRendering='pixelated'")
            svg.screenshot(path=tmp/f'nearest-{n}-{mode}.png')
        page.evaluate('doc.close()')
    for n,w,h,count in rows:
        with Image.open(refs[n-1]) as im:
            assert im.size==(w,h)
        for size in [(w,h),(round(w*.4),round(h*.4))]:
            ref=ink(refs[n-1],size)
            scores=[overlap(ink(tmp/f'{prefix}{n}-{mode}.png',size),ref)
                    for prefix in ('','web-','nearest-') for mode in ('false','true')]
            print(source.name,n,size,'Java, Chromium auto, Chromium pixelated, exact / rounded',*(round(float(x),4) for x in scores))
            assert all(b>a for a,b in zip(scores[::2],scores[1::2])),scores
            assert min(scores[1],scores[5])>(.87 if size==(w,h) else .95),scores


if __name__=='__main__':
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
        Thread(target=server.serve_forever,daemon=True).start()
        url='http://127.0.0.1:%d/'%server.server_port
        for name,pages in [('_provini.afp',[4,6,8,12,14]),('_provini (1).afp',[6,14])]:
            with TemporaryDirectory() as tmp:
                compare(pw,url,Path(sys.argv[1])/name,Path(tmp),pages)
        server.shutdown()
