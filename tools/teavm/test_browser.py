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


def illustrated():
    data = bytes.fromhex('70009101ff94090002d002d000020001950203019601189b080001000000080808fe920006ff00000000ff93007100')
    image = field('d3a8fb') + field('d3eefb', data[:8]) + field('d3eefb', data[8:]) + field('d3a9fb')
    return field('d3a8a8') + page('RGB').replace(field('d3a9af'), image*2 + field('d3a9af')) + field('d3a9a8')


def unicode_file(restricted=False):
    # Installed test font only. No font files are copied into the package.
    font = bytearray(Path('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf').read_bytes())
    if restricted:
        # Minimal synthetic sfnt directory. Rejected before reaching FontFace.
        font = bytes.fromhex('0001000000010000000000004f532f32000000000000001c0000000a') + bytes(8) + b'\0\2'
    oid = bytes.fromhex('181000410000000006072b120004010133') + bytes(7)
    name = 'Test'.encode('utf-16be')
    encoding = bytes.fromhex('0601000004b0')
    resource = b'FONT0001'
    body = resource + bytes.fromhex('00000a2192') + bytes(7) + oid + encoding + bytes.fromhex('0c020100') + name
    fields = field('d3a8c6', resource) + field('d3a8ce', body) + field('d3a892', resource+oid)
    fields += b''.join(field('d3ee92', font[p:p+8192]) for p in range(0,len(font),8192))
    fields += field('d3a992', resource) + field('d3a9ce', resource) + field('d3a9c6', resource)
    mdr = encoding + bytes.fromhex('0c02de00') + name + bytes.fromhex('0502be0001') + oid
    mdr += bytes.fromhex('108b0020016800000000000300010000')
    mdr = field('d3abc3', (len(mdr)+2).to_bytes(2,'big') + mdr)
    def uct(text):
        data = text.encode('utf-16be')
        return bytes.fromhex('2bd3106a0100') + len(data).to_bytes(2,'big') + bytes.fromhex('00000501') + bytes(6) + data
    text = field('d3ee9b', bytes.fromhex('2bd304c7009604d3012c03f001') + uct('سل')) + field('d3ee9b', uct('ام'))
    geometry = field('d3a6af', bytes.fromhex('00000bb80bb80009f6000ce4000000'))
    return (fields + field('d3a8a8') + field('d3a8af') + field('d3a8c9') + mdr + geometry + field('d3a9c9')
            + field('d3a89b') + text + field('d3a99b') + field('d3a9af') + field('d3a9a8'))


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
            window.generated = []
            const parse = DOMParser.prototype.parseFromString
            DOMParser.prototype.parseFromString = function(xml, type) {
                window.generated.push(xml)
                return parse.call(this, xml, type)
            }
        }""")
        tab.goto(f'http://127.0.0.1:{server.server_port}')
        requests = []
        tab.on('request', lambda request: requests.append(request.url) if request.method != 'GET' else None)

        def load(data, message):
            tab.locator('[type=file]').set_input_files({'name':'test.afp', 'mimeType':'application/octet-stream', 'buffer':data})
            expect(tab.locator('output')).to_contain_text(message, timeout=30000)

        for data, message in [(doc[:-9], 'Invalid AFP structure'), (b'\x5a', 'Truncated field header'),
                              (field('d3a9af'), 'Invalid AFP structure')]:
            load(data, message)
            expect(tab.locator('svg')).to_have_count(0)
        load(doc, 'Page 1 of 2')
        expect(tab.locator('text')).to_have_text('AFP & <1>')
        tab.locator('#next').click()
        expect(tab.locator('text')).to_have_text('Second')
        assert tab.evaluate("generated.join('')") == reference
        assert tab.evaluate("""async () => {
            const img = new Image()
            img.src = 'data:image/svg+xml,' + encodeURIComponent(generated[1])
            await img.decode()
            const ctx = document.createElement('canvas').getContext('2d')
            ctx.drawImage(img, 0, 0)
            return ctx.getImageData(0,0,300,150).data.some(x => x)
        }""")

        big = field('d3a8a8') + page('First') * 1000 + page('Last') + field('d3a9a8')
        load(big, 'Page 1 of 1001')
        tab.locator('[type=number]').fill('1001')
        tab.locator('[type=number]').press('Enter')
        expect(tab.locator('text')).to_have_text('Last')
        expect(tab.locator('svg')).to_have_count(1)
        tab.locator('#previous').click()
        expect(tab.locator('output')).to_have_text('Page 1000 of 1001')

        load(illustrated(), 'Page 1 of 1')
        expect(tab.locator('image')).to_have_count(2)
        assert tab.evaluate("""async () => {
            const img = new Image()
            img.src = document.querySelector('image').getAttribute('href')
            await img.decode()
            const ctx = document.createElement('canvas').getContext('2d')
            ctx.drawImage(img,0,0)
            return ctx.getImageData(0,0,2,1).data.join(',') === '255,0,0,255,0,0,255,255'
        }""")
        load(unicode_file(), 'Page 1 of 1')
        expect(tab.locator('text')).to_have_count(1)
        expect(tab.locator('text')).to_contain_text('سلام')
        assert tab.evaluate("""() => {
            const run = document.querySelector('text')
            const family = run.getAttribute('font-family')
            return [...document.fonts].some(f => f.family === family && f.status === 'loaded')
                && run.getComputedTextLength() > 0
        }""")
        tab.locator('#cancel').click()
        assert tab.evaluate('document.fonts.size') == 0
        load(unicode_file(True), 'restricted')
        expect(tab.locator('svg')).to_have_count(0)
        assert not requests
        browser.close()
    server.shutdown()
