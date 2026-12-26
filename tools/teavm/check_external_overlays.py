"""Opt-in local check after check_pack.py. Pass the afplib samples testdata directory."""
import base64
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import os
from pathlib import Path
import sys
from threading import Thread

from PIL import Image
from playwright.sync_api import sync_playwright
import zxingcpp

fixtures = {
    'start': 'dd32a736fb504ed4535bb074c92d1be1194dc1fd43c867c0a499820cf7ebc8e4',
    'ende': '159024be1a97401890a2d68c29c9393238a3a7c750879dacb076ab0f0858a2fb',
}


def check(page, folder, name, digest):
    source = folder / (name + '.afp')
    data = source.read_bytes()
    assert sha256(data).hexdigest() == digest
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(source)
    result = page.evaluate("""async () => {
        const {openAfp} = await import('/index.mjs')
        window.handle = await openAfp(document.querySelector('input').files[0])
        const svg = await handle.page(1)
        document.querySelector('main').append(svg)
        await document.fonts.ready
        return [handle.pageCount, svg.viewBox.baseVal.width, svg.viewBox.baseVal.height,
                svg.querySelectorAll('line').length,
                Array.from(svg.querySelectorAll('text'), t => t.textContent)]
    }""")
    count, width, height, lines, runs = result
    assert count == 1 and abs(width-595.2) < .001 and abs(height-841.8) < .001
    assert lines == 4 and [s.strip('\u2066\u2069') for s in runs] == [name.upper()] * 8
    rgba = page.evaluate("""async () => {
        const image=await handle.raster(1,1488,2105,{strict:true})
        const c=document.createElement('canvas')
        c.width=image.width
        c.height=image.height
        c.getContext('2d').putImageData(image,0,0)
        return c.toDataURL().split(',')[1]
    }""")
    raster=Image.open(BytesIO(base64.b64decode(rgba)))
    decoded=zxingcpp.read_barcodes(raster)
    assert len(decoded)==1 and decoded[0].format==zxingcpp.BarcodeFormat.DataMatrix
    assert decoded[0].bytes==data[data.rindex(bytes.fromhex('d3eeeb'))+21:][:34]
    pixels = page.locator('main > svg').screenshot()
    codes = zxingcpp.read_barcodes(Image.open(BytesIO(pixels)))
    assert len(codes) == 1 and codes[0].format == zxingcpp.BarcodeFormat.DataMatrix
    assert codes[0].bytes == data[data.rindex(bytes.fromhex('d3eeeb')) + 21:][:34]
    if '--xafp-jar' in sys.argv[2:]:
        from compare_overlay_ink import compare_xafp, check_modules
        check_modules(data, pixels)
        compare_xafp(sys.argv[sys.argv.index('--xafp-jar')+1], data, name, pixels)
    if '--compare-readafp' in sys.argv[2:]:
        from compare_readafp import compare
        compare(page, data, name, pixels)
    page.evaluate('handle.close()')
    print(name, 'page geometry, 4 rules, 8 text runs and Data Matrix payload passed')


if __name__ == '__main__':
    handler = partial(SimpleHTTPRequestHandler, directory='target/consumer')
    with ThreadingHTTPServer(('127.0.0.1', 0), handler) as server, sync_playwright() as pw:
        Thread(target=server.serve_forever, daemon=True).start()
        browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        tab = browser.new_page(viewport={'width': 820, 'height': 1150}, device_scale_factor=3)
        tab.goto(f'http://127.0.0.1:{server.server_port}/')
        for stem, checksum in fixtures.items():
            check(tab, Path(sys.argv[1]), stem, checksum)
        browser.close()
        server.shutdown()
