"""Exercise the actual file picker, worker, SVG image decoding and failure recovery."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import shutil
import subprocess
from threading import Thread
from playwright.sync_api import sync_playwright, expect


def field(tag, data=b''):
    return b'\x5a' + (8 + len(data)).to_bytes(2, 'big') + bytes.fromhex(tag) + bytes(3) + data


def page(title):
    text = title.encode('cp500')
    controls = bytes.fromhex('2bd304c7009604d3012c07e50064000500') + bytes([len(text)+2, 0xda]) + text
    return (field('d3a8af') + field('d3a8c9') + field('d3a6af', bytes.fromhex('00000bb80bb80009f6000ce4000000'))
            + field('d3a9c9') + field('d3a89b') + field('d3ee9b', controls[:7]) + field('d3ee9b', controls[7:])
            + field('d3a99b') + field('d3a9af'))


doc = field('d3a8a8') + page('AFP & <1>') + page('Second') + field('d3a9a8')
fixture = Path('target/preview.afp')
fixture.write_bytes(doc)
cp = 'target/preview-classes:' + Path('target/preview.cp').read_text().strip()
reference = subprocess.check_output(['java', '--limit-modules', 'java.base,jdk.charsets', '-cp', cp, 'Reference', str(fixture)], text=True)
assert 'AFP &amp; &lt;1&gt;' in reference and '<line ' in reference and 'Second' in reference

with ThreadingHTTPServer(('127.0.0.1', 0), partial(SimpleHTTPRequestHandler, directory='target/viewer')) as server:
    Thread(target=server.serve_forever, daemon=True).start()
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN') or shutil.which('google-chrome'))
        tab = browser.new_page()
        tab.on('pageerror', lambda error: print(error))
        tab.on('console', lambda message: print(message.text))
        tab.add_init_script("""{
            const create = URL.createObjectURL.bind(URL)
            window.pages = new Map()
            URL.createObjectURL = blob => {
                const url = create(blob)
                window.pages.set(url,blob)
                return url
            }
        }""")
        tab.goto(f'http://127.0.0.1:{server.server_port}')
        requests = []
        tab.on('request', lambda request: requests.append(request.url) if request.method != 'GET' else None)
        for data, message in [(doc, 'Pages rendered: 2'), (doc[:-9], 'Invalid AFP structure'),
                              (b'\x5a', 'Truncated field header'), (field('d3a9af'), 'Invalid AFP structure'),
                              (doc, 'Pages rendered: 2')]:
            tab.locator('input').set_input_files({'name':'test.afp', 'mimeType':'application/octet-stream', 'buffer':data})
            expect(tab.locator('output')).to_contain_text(message, timeout=15000)
            expect(tab.locator('img')).to_have_count(2 if data == doc else 0)
        actual = tab.evaluate("""async () => (await Promise.all(
            Array.from(document.images, img => window.pages.get(img.src).text()))).join('')""")
        assert actual == reference, actual
        assert tab.evaluate("""async () => {
            for (const img of document.images) {
                await img.decode()
                const canvas = document.createElement('canvas')
                canvas.width = img.naturalWidth
                canvas.height = img.naturalHeight
                const ctx = canvas.getContext('2d')
                ctx.drawImage(img, 0, 0)
                if (!ctx.getImageData(0,0,canvas.width,canvas.height).data.some(x => x)) return false
            }
            return true
        }""")
        assert not requests
        browser.close()
    server.shutdown()
