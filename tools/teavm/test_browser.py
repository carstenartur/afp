"""Exercise the actual file picker, worker, SVG image decoding and failure recovery."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import shutil
import subprocess
from threading import Thread
from playwright.sync_api import sync_playwright, expect
from core_classpath import with_portable
from icc_fixture import fixture as icc_fixture
from check_contents import check_comparison, check_document_tools


def field(tag, data=b''):
    return b'\x5a' + (8 + len(data)).to_bytes(2, 'big') + bytes.fromhex(tag) + bytes(3) + data


def page(title):
    text = title.encode('cp500')
    controls = bytes.fromhex('2bd304c7009604d3012c07e50064000500') + bytes([len(text)+2, 0xda]) + text
    return (field('d3a8af') + field('d3a8c9') + field('d3a6af', bytes.fromhex('00000bb80bb80009f6000ce4000000'))
            + field('d3a9c9') + field('d3a89b') + field('d3ee9b', controls[:7]) + field('d3ee9b', controls[7:])
            + field('d3a99b') + field('d3a9af'))


def rotated_overlay():
    name = 'FORM0001'.encode('cp500')
    rule = bytes.fromhex('2bd304c7000a04d3001407e40064000a00')
    return (field('d3a8c6', name) + field('d3a8ce', name + bytes.fromhex('00000a21fc00000000000000'))
            + field('d3a8df', name) + field('d3a8c9')
            + field('d3a6af', bytes.fromhex('00000bb80bb8000700000900000000'))
            + field('d3b19b', bytes.fromhex('00000bb80bb80007000009000000')) + field('d3a9c9')
            + field('d3a89b') + field('d3ee9b', rule) + field('d3a99b') + field('d3a9df', name)
            + field('d3a9ce', name) + field('d3a9c6', name) + field('d3a8a8') + field('d3a8af')
            + field('d3a8c9') + field('d3abd8', bytes.fromhex('0012042402010c028400') + name)
            + field('d3a6af', bytes.fromhex('0000096012c0000700000900000000')) + field('d3a9c9')
            + field('d3afd8', name + bytes.fromhex('0000640000c82d00')) + field('d3a9af') + field('d3a9a8'))


def illustrated():
    data = bytes.fromhex('70009101ff94090002d002d000020001950203019601189b080001000000080808fe920006ff00000000ff93007100')
    image = field('d3a8fb') + field('d3eefb', data[:8]) + field('d3eefb', data[8:]) + field('d3a9fb')
    return field('d3a8a8') + page('RGB').replace(field('d3a9af'), image*2 + field('d3a9af')) + field('d3a9a8')


def foca(outline=False, double=False, short=False, sections=False, mixed=None):
    def name(s):
        return s.encode('cp500')

    def resource(label, kind, fields):
        return (field('d3a8ce', name(label) + bytes.fromhex('00000a21') + bytes([kind]) + bytes(7))
                + fields + field('d3a9ce', name(label)))

    glyph = name('GLYPH001')
    code = b'BA' if double else b'A'
    content = b'AABA' if sections else code*2
    if short: content = content[:-1]
    cp = resource('TESTPAGE', 0x41,
                  field('d3a887', name('TESTPAGE')) + field('d3a687', bytes(32)+bytes.fromhex('00080000000100000000')+(bytes.fromhex('6200') if double else b''))
                  + field('d3a787', glyph + bytes.fromhex('800b404088' if double else '800a004088')) + field('d38c87', glyph + bytes(1) + code)
                  + field('d3a987', name('TESTPAGE')))
    strike = resource('TESTFONT', 0x40,
                      field('d3a889', name('TESTFONT')) + field('d3a689', bytes(80))
                      + field('d3a789', bytes.fromhex('01050000000009600960000700031a1c000000041608'))
                      + field('d3a289', bytes.fromhex('0007000300000000')) + field('d3ae89', bytes(26))
                      + field('d3ac89', bytes(22)) + field('d38c89', glyph+b'\x00\x0a'+bytes(16)+b'\x00\x04')
                      + field('d3ee89', bytes.fromhex('808080ff')) + field('d3a989', name('TESTFONT')))
    if outline:
        pfb = Path('/usr/share/fonts/X11/Type1/NimbusRoman-Regular.pfb').read_bytes()
        checksum = bytes(sum(pfb[i::4]) % 256 for i in range(4))
        data = (len(pfb)+10).to_bytes(4,'big') + checksum + b'\0\2' + pfb
        names = bytes([2,3]) + glyph + bytes.fromhex('0000000e0241')
        ctrl = bytearray(42)
        ctrl[:10] = bytes.fromhex('011f0000020203e803e8')
        ctrl[14:16] = bytes([26,10])
        ctrl[20] = 22
        ctrl[28:32] = len(data).to_bytes(4,'big')
        ctrl[35:] = bytes.fromhex('0c000000100001')
        strike = resource('TESTFONT', 0x40, field('d3a889', name('TESTFONT'))
                          + field('d3a689', bytes(36)+bytes([0,180])+bytes(42)) + field('d3a789', ctrl)
                          + field('d3ae89', bytes(26)) + field('d3ac89', bytes(22))
                          + field('d38c89', glyph+bytes.fromhex('02ee')) + field('d3ab89', names)
                          + b''.join(field('d3ee89', data[i:i+8192]) for i in range(0,len(data),8192))
                          + field('d3a989', name('TESTFONT')))
    pairs = b''.join(name('TESTFONTTESTPAGE')+bytes(8)+bytes([section]) for section in ([65,66] if sections else [0]))
    alias = resource('TESTNAME', 0x42,
                     field('d3a88a', name('TESTNAME')) + field('d3a78a', bytes([25, 1]))
                     + field('d38c8a', pairs) + field('d3a98a', name('TESTNAME')))
    mapping = field('d3ab8a', bytes.fromhex('00120c028400')+name('TESTNAME')+bytes.fromhex('04240502'))
    controls = bytes.fromhex('2bd304c7006404d300c803f102')
    text = field('d3ee9b', controls+bytes([len(content)+2,218])+content)
    if mixed is not None:
        def mapped(label,wide,scalars):
            desc = bytes(32)+bytes.fromhex('00080000000100000000')+bytes([98 if wide else 97,0])
            control = glyph+bytes([0,255 if wide else 254,64,64,136])+(63).to_bytes(4,'big')
            group = glyph+bytes(1)+(b'BA' if wide else b'A')+bytes([len(scalars)])
            group += b''.join(c.to_bytes(4,'big') for c in scalars)
            return resource(label,65,field('d3a887',name(label))+field('d3a687',desc)+field('d3a787',control)
                            +field('d38c87',group)+field('d3a987',name(label)))
        cp = mapped('TESTPAGE',False,[38,60])+mapped('WIDEPAGE',True,[117,776,0x1f680])
        mapping = field('d3ab8a',bytes.fromhex('00120c028400')+name('TESTNAME')+bytes.fromhex('04240502')
                        +bytes.fromhex('001e0c028600')+name('TESTFONT')+bytes.fromhex('0c028500')
                        +name('WIDEPAGE')+bytes.fromhex('04240503'))
        text = b''.join(field('d3ee9b',(controls if i==0 else bytes.fromhex('2bd3'))+bytes([len(run)+2,218])+run)
                        for i,run in enumerate(mixed))
    start = page('A').split(field('d3a89b'))[0].replace(field('d3a9c9'), mapping+field('d3a9c9'))
    return (field('d3a8c6', name('RESGROUP')) + cp + alias + strike + field('d3a9c6', name('RESGROUP'))
            + field('d3a8a8') + start + field('d3a89b') + text
            + field('d3a99b') + field('d3a9af') + field('d3a9a8'))


def compressed(bad=False):
    from PIL import Image
    from io import BytesIO

    def image(kind, payload, width=8):
        data = (bytes.fromhex('70009101ff94090002d002d0') + width.to_bytes(2, 'big') + bytes.fromhex('00029502')
                + bytes([kind, 1]) + (bytes.fromhex('960118') if kind == 131 else b'')
                + bytes.fromhex('fe92') + len(payload).to_bytes(2, 'big') + payload + bytes.fromhex('93007100'))
        return field('d3a8fb') + field('d3eefb', data[:26]) + field('d3eefb', data[26:]) + field('d3a9fb')

    encoded = BytesIO()
    Image.new('RGB', (8, 2), (224, 40, 100)).save(encoded, 'JPEG')
    pictures = image(131, encoded.getvalue(), 7 if bad else 8)
    for mode in [128, 129, 130]:
        # Four white and four black pixels, repeated on the second row.
        eol = '0'*11 + '1'
        bits = {128:(eol+'1011011')*2, 129:eol+'11011011'+eol+'011', 130:'001101101111'}[mode]
        bits += '0' * (-len(bits) % 8)
        pictures += image(mode, int(bits, 2).to_bytes(len(bits)//8, 'big'))
    return field('d3a8a8') + page('JPEG').replace(field('d3a9af'), pictures+field('d3a9af')) + field('d3a9a8')


def vertical_font():
    # A has a 600-unit vertical advance. Only vert substitution to B yields 1200.
    from io import BytesIO
    from fontTools.fontBuilder import FontBuilder
    from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
    from fontTools.ttLib import TTFont
    font = TTFont('target/boxes.ttf')
    builder = FontBuilder(font=font)
    builder.setupVerticalMetrics({g:(1200 if g=='B' else 600,100) for g in font.getGlyphOrder()})
    builder.setupVerticalHeader(ascent=800,descent=-200)
    addOpenTypeFeaturesFromString(font,'feature vert { sub A by B; } vert;')
    output = BytesIO()
    font.save(output)
    return output.getvalue()


def glc(font, bad, glyph):
    import hashlib
    def component(n):
        digits = [n & 127]
        while n > 127:
            n >>= 7
            digits.insert(0,128 | (n & 127))
        return bytes(digits)
    digest = int.from_bytes(hashlib.md5(font, usedforsecurity=False).digest(),'big')
    body = bytes.fromhex('2b1200040105') + component(digest+int(bad)) + component(len(font)) + bytes(3)
    oid = bytes([6,len(body)]) + body
    def chain(ref):
        return (bytes.fromhex('2bd3') + bytes([10+len(ref),109,0,100,len(ref)]) + bytes(5) + ref
                + bytes.fromhex('068b000000') + bytes([glyph]) + bytes.fromhex('068d00000000068e0000000a'))
    return chain(oid)+chain(b'')


def unicode_file(restricted=False, collection=False, angle=0, explicit=False, bad=False, custom=None, glyph=1):
    # Installed test font only. No font files are copied into the package.
    font = bytearray(Path('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf').read_bytes())
    if custom is not None: font = custom
    if restricted:
        # Minimal synthetic sfnt directory. Rejected before reaching FontFace.
        font = bytes.fromhex('0001000000010000000000004f532f32000000000000001c0000000a') + bytes(8) + b'\0\2'
    oid = bytes.fromhex('181000410000000006072b120004010133') + bytes(7)
    name = 'Test'.encode('utf-16be')
    def identifier(kind, value):
        return bytes([len(value)+4, 2, kind, 0]) + value
    members = identifier(1, name)
    if collection:
        from fontTools.ttLib import TTCollection, TTFont
        from io import BytesIO
        fonts = TTCollection()
        fonts.fonts = [TTFont('/usr/share/fonts/truetype/dejavu/DejaVu'+family+'.ttf') for family in ['Serif', 'Sans']]
        output = BytesIO()
        fonts.save(output)
        font = output.getvalue()
        oid = oid.replace(b'\x33', b'\x35')
        name = 'DejaVu Sans'.encode('utf-16be')
        other = 'DejaVu Serif'.encode('utf-16be')
        members = identifier(0x6e, name) + identifier(0x7e, other) + identifier(0x6e, other)
    encoding = bytes.fromhex('0601000004b0')
    resource = b'FONT0001'
    body = resource + bytes.fromhex('00000a2192') + bytes(7) + oid + encoding + members
    fields = field('d3a8c6', resource) + field('d3a8ce', body) + field('d3a892', resource+oid)
    fields += b''.join(field('d3ee92', font[p:p+8192]) for p in range(0,len(font),8192))
    fields += field('d3a992', resource) + field('d3a9ce', resource) + field('d3a9c6', resource)
    mdr = encoding + identifier(0xde, name) + bytes.fromhex('0502be0001') + oid
    mdr += bytes.fromhex('108b002001680000') + (128*angle).to_bytes(2,'big') + bytes.fromhex('000300010000')
    mdr = field('d3abc3', (len(mdr)+2).to_bytes(2,'big') + mdr)
    def uct(text):
        data = text.encode('utf-16be')
        return bytes.fromhex('2bd3106a0100') + len(data).to_bytes(2,'big') + bytes.fromhex('00000501') + bytes(6) + data
    text = field('d3ee9b', bytes.fromhex('2bd304c7009604d3012c03f001') + uct('سل')) + field('d3ee9b', uct('ام'))
    if explicit or angle or custom:
        run = glc(font,bad,glyph if custom else 36) if explicit else uct('AA')
        controls = bytes.fromhex('2bd304c7009604d3012c03f001') + run
        text = field('d3ee9b', controls[:22]) + field('d3ee9b', controls[22:])
    if collection:
        extra = bytearray(uct('e\u0301'))
        extra[8] = 0x40
        extra[10] = 0x12
        extra[16:18] = (900).to_bytes(2, 'big')
        text += field('d3ee9b', extra)
    geometry = field('d3a6af', bytes.fromhex('00000bb80bb80009f6000ce4000000'))
    return (fields + field('d3a8a8') + field('d3a8af') + field('d3a8c9') + mdr + geometry + field('d3a9c9')
            + field('d3a89b') + text + field('d3a99b') + field('d3a9af') + field('d3a9a8'))


def translucent_gradient(kind):
    from io import BytesIO
    from fontTools.ttLib import TTFont
    from fontTools.ttLib.tables.otTables import CompositeMode
    from copy import deepcopy
    font = TTFont('target/paint.ttf' if kind in ('sweep','nested') else 'target/gradients.ttf')
    records = font['COLR'].table.BaseGlyphList.BaseGlyphPaintRecord
    paint = records[int(kind in ('radial','cone','nested'))].Paint
    if kind=='nested':
        # Six successive XORs exceed the old four-pair fallback threshold.
        paint.CompositeMode = CompositeMode.XOR
        paint.SourcePaint.Paint.Alpha = .5
        for _ in range(5):
            paint.BackdropPaint = deepcopy(paint)
    else:
        fill = paint.Paint
        fill.ColorLine.ColorStop[0].Alpha = .25
        if kind=='cone':
            fill.x0, fill.y0, fill.r0 = 0,350,100
            fill.x1, fill.y1, fill.r1 = 400,350,100
        if kind=='extended':
            fill.ColorLine.ColorStop[0].StopOffset = -.25
            fill.ColorLine.ColorStop[1].StopOffset = 1.25
    stream = BytesIO()
    font.save(stream)
    return stream.getvalue()


def check_vector_gradients(tab,load):
    from base64 import b64decode
    for kind in ['linear','radial','sweep','extended','cone','nested']:
        glyph = 2 if kind in ('radial','cone','nested') else 1
        load(unicode_file(custom=translucent_gradient(kind),explicit=True,glyph=glyph),'Page 1 of 1')
        expect(tab.locator('image')).to_have_count(2)
        href = tab.locator('image').first.get_attribute('href')
        assert href.startswith('data:image/svg+xml;base64,'), kind
        xml = b64decode(href.split(',')[1])
        assert b'<image' not in xml and b'data:' not in xml
        if kind=='sweep':
            assert b'conic-gradient(' in xml and xml.count(b'<path')<10
        if kind=='nested':
            assert b'<mask' in xml
        # The original box is 400 by 700 units at 72 pixels per 1000 units.
        # Sample halfway along the color line at native size and 8x zoom.
        x = dict(radial=21.6, sweep=5, cone=7.2, nested=5).get(kind,14.4)
        samples = tab.evaluate("""async x => {
            const img = new Image()
            img.src = document.querySelector('image').getAttribute('href')
            await img.decode()
            return [1,8].map(scale=>{
                const ctx = document.createElement('canvas').getContext('2d')
                ctx.canvas.width = img.width*scale
                ctx.canvas.height = img.height*scale
                ctx.drawImage(img,0,0,ctx.canvas.width,ctx.canvas.height)
                return [...ctx.getImageData(Math.floor(x*scale),Math.floor(25.8*scale),1,1).data]
            })
        }""",x)
        for sample in samples:
            if kind=='nested':
                assert abs(sample[3]-128)<=3, (kind,samples)
            else:
                # Premultiplied red at 25% opacity and opaque blue at midpoint.
                assert all(abs(a-b)<=10 for a,b in zip(sample,[51,0,204,159])), (kind,samples)

        if kind=='sweep':
            # Verify the embedded image also paints on the white AFP page.
            from io import BytesIO
            from PIL import Image
            mark = tab.locator('main svg image').first
            patch = Image.open(BytesIO(mark.screenshot(timeout=5000))).convert('RGB')
            r,g,b = patch.getpixel((patch.width//5,patch.height//2))
            assert 95<r<165 and 65<g<125 and b>190, (r,g,b)


def check_composites(tab):
    # The source covers only the left sample. The backdrop covers both.
    from io import BytesIO
    from fontTools.ttLib import TTFont
    from fontTools.ttLib.tables.otTables import CompositeMode
    for mode in CompositeMode:
        f=TTFont('target/paint.ttf')
        f['COLR'].table.BaseGlyphList.BaseGlyphPaintRecord[1].Paint.CompositeMode=mode
        stream=BytesIO()
        f.save(stream)
        b=unicode_file(custom=stream.getvalue(),explicit=True,glyph=2)
        result=tab.evaluate("""async bytes=>{
          const {openAfp}=await import('./index.mjs')
          const doc=await openAfp(new Blob([new Uint8Array(bytes)]))
          try {
            const svg=await doc.page(1)
            const img=new Image()
            img.src=svg.querySelector('image').getAttribute('href')
            if (!img.src.startsWith('data:image/svg+xml;base64,')) throw Error('Expected vector composition')
            await img.decode()
            const ctx=document.createElement('canvas').getContext('2d')
            ctx.drawImage(img,0,0)
            return [5,23].map(x=>[...ctx.getImageData(x,25,1,1).data])
          } finally {doc.close()}
        }""",list(b))
        inside=mode.name not in {"CLEAR","SRC_OUT","DEST_OUT","XOR"}
        outside=mode.name not in {"CLEAR","SRC","SRC_IN","DEST_IN","SRC_OUT","DEST_ATOP"}
        assert result[0][3]==255*inside and result[1][3]==255*outside, (mode.name,result)


doc = field('d3a8a8') + page('AFP & <1>') + page('Second') + field('d3a9a8')
icc_fixture(field)

# Synthetic fonts only. The same bytes travel to the macOS Safari job.
for kind in ['linear','radial','sweep','nested','solid','text']:
    font = (Path('target/solid.ttf').read_bytes() if kind in ('solid','text')
            else translucent_gradient(kind))
    Path('target/consumer/'+kind+'.afp').write_bytes(unicode_file(
        custom=font,explicit=kind!='text',glyph=2 if kind in ('radial','nested') else 1))
fixture = Path('target/preview.afp')
fixture.write_bytes(doc)
cp = with_portable(os.pathsep.join(['target/preview-classes', Path('target/preview.cp').read_text().strip()]))
reference = subprocess.check_output(['java', '--limit-modules', 'java.base,jdk.charsets', '-cp', cp, 'Reference', str(fixture)], text=True)
assert 'AFP &amp; &lt;1&gt;' in reference and '<line ' in reference and 'Second' in reference

with ThreadingHTTPServer(('127.0.0.1', 0), partial(SimpleHTTPRequestHandler, directory='target/consumer')) as server:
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
            tab.locator('#document').set_input_files({'name':'test.afp', 'mimeType':'application/octet-stream', 'buffer':data})
            expect(tab.locator('output')).to_contain_text(message, timeout=30000)

        # Exercise the optional reactor and ensure a rejected profile is consumed once.
        invalid = (132).to_bytes(4, 'big') + bytes(128)
        tab.locator('#cmyk').set_input_files(dict(name='bad.icc', mimeType='application/octet-stream', buffer=invalid))
        load(doc, 'Invalid or unsupported CMYK ICC device profile')
        assert tab.locator('#cmyk').evaluate('input => input.files.length') == 0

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

        # Inspect without changing the displayed page. Never inject payload as HTML.
        note = field('d3eeee', b'<img id="unsafe" src="/private">')
        tag = field('d3a090', bytes.fromhex('05020b00c105360000c2'))
        extra = doc.replace(field('d3a8af'),field('d3a8af') + note,1)
        extra = extra.replace(field('d3a9c9'),field('d3a9c9') + tag,1)
        load(extra, 'Page 1 of 2')
        tab.locator('#inspect summary').click()
        rows = tab.locator('#field-list button')
        expect(rows).to_have_count(2)
        expect(tab.locator('#field-bytes')).to_have_text('')
        rows.first.click()
        expect(tab.locator('#field-bytes')).to_contain_text('3C 69 6D 67')
        expect(tab.locator('#unsafe')).to_have_count(0)
        rows.last.click()
        expect(tab.locator('#field-bytes')).to_contain_text('Value (IBM500 preview) B')
        tab.locator('#field-kind').select_option('all')
        expect(rows.first).to_contain_text('BDT')
        tab.locator('#cancel').click()
        expect(tab.locator('#field-bytes')).to_have_text('')
        load(field('d3a8a8') + note*65 + b'\x5a', 'Truncated field header')
        tab.locator('#inspect summary').click()
        expect(rows).to_have_count(60)
        tab.locator('#field-more').click()
        expect(rows).to_have_count(5)
        expect(tab.locator('#field-summary')).to_contain_text('Invalid header')
        tab.locator('#cancel').click()

        # Invalid XpgUnits on two pages. Validation must survive a failed preview,
        # keep private NOPs out of the report and use physical offsets across pages.
        def invalid_page(name):
            return (field('d3a8af', name.encode('cp500')) + field('d3a8c9', 'ACTIVE01'.encode('cp500'))
                    + field('d3a6af', bytes.fromhex('000000000bb80009f6000ce4000000'))
                    + field('d3a9c9') + field('d3a9af'))

        broken = (field('d3a8a8', 'DOCUMENT'.encode('cp500') + bytes(2)) + invalid_page('PAGE0001')
                  + note + invalid_page('PAGE0002') + field('d3a9a8'))
        load(broken, 'Invalid page geometry')
        tab.locator('#validation summary').click()
        expect(tab.locator('#issues button')).to_have_count(0)
        # Cancel in the same event-loop turn, before even a warm worker can reply.
        tab.evaluate("""() => {
            document.querySelector('#check-run').click()
            document.querySelector('#check-stop').click()
        }""")
        expect(tab.locator('#check-summary')).to_have_text('Validation stopped.')
        expect(tab.locator('#check-save')).to_be_hidden()
        tab.locator('#check-run').click()
        errors = tab.locator('#issues button').filter(has_text='AFP-PGD-003')
        expect(errors).to_have_count(2, timeout=30000)
        errors.first.click()
        expect(tab.locator('#check-data a')).to_have_attribute('href',
                'https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf#page=342')
        expect(tab.locator('#check-jump')).to_have_text('Inspect byte 64')
        # A report can precede the outline. Its links must remain usable when
        # rendering fails, without opening adjacent private bytes automatically.
        tab.locator('#validation summary').click()
        tab.locator('#contents-toggle').click()
        badges = tab.locator('#contents-list .error')
        expect(badges).to_have_count(3)
        tab.locator('#contents-problems').check()
        expect(tab.locator('#contents-list small').first).to_have_text('Document 1')
        badges.last.click()
        expect(errors.last).to_have_attribute('aria-pressed', 'true')
        expect(tab.locator('#check-bytes')).to_be_hidden()
        errors.first.click()
        expect(tab.locator('#check-bytes')).to_be_hidden()
        tab.locator('#check-jump').click()
        expect(tab.locator('#check-bytes mark')).to_have_text('00')
        errors.last.click()
        expect(tab.locator('#check-bytes')).to_be_hidden()
        expect(tab.locator('#check-jump')).to_have_text(
            'Inspect byte ' + str(64 + len(invalid_page('PAGE0001')) + len(note)))
        with tab.expect_download() as downloaded:
            tab.locator('#check-save').click()
        raw = downloaded.value.path().read_text(encoding='utf-8')
        assert '/private' not in raw
        report = json.loads(raw)
        assert [i['page'] for i in report['issues'] if i['code'] == 'AFP-PGD-003'] == [1, 2]
        tab.locator('#cancel').click()
        expect(tab.locator('#issues button')).to_have_count(0)
        expect(tab.locator('#check-save')).to_be_hidden()

        expect(tab.locator('#contents-list li')).to_have_count(0)
        expect(tab.locator('#contents-toggle')).to_be_hidden()

        # Duplicate group names are independent. Changing files while the panel
        # is open must erase all decoded metadata and stale worker messages.
        group = field('d3a8ad', 'GROUP001'.encode('cp500'))
        end = field('d3a9ad')
        start = field('d3a8a8', 'DOCUMENT'.encode('cp500') + bytes(2))
        grouped = (start + group + tag + note + page('First') + group + page('Second')
                   + end + end + field('d3a9a8') + start + page('Third') + field('d3a9a8'))
        load(grouped, 'Page 1 of 3')
        expect(tab.locator('#contents')).to_be_hidden()
        tab.locator('#contents-toggle').click()
        tab.locator('#contents-labels').check()
        tree = tab.locator('#contents-list')
        expect(tree).to_contain_text('TLE · A = B')
        expect(tree).not_to_contain_text('/private')
        expect(tab.locator('#unsafe')).to_have_count(0)
        tab.locator('[aria-label="Expand Group 2"]').click()
        tree.locator('.destination').filter(has_text='Page 2').click()
        expect(tab.locator('text')).to_have_text('Second')
        tree.locator('.destination').filter(has_text='Document 2').click()
        expect(tab.locator('text')).to_have_text('Third')
        expect(tab.locator('#contents-position')).to_have_text('Document 2 · Page 1 of 1 · File page 3')

        check_document_tools(tab, load, field, page)
        check_comparison(tab, load, field, page)
        big = field('d3a8a8') + page('First') * 1000 + page('Last') + field('d3a9a8')
        load(big, 'Page 1 of 1001')
        expect(tab.locator('#contents')).to_be_hidden()
        expect(tab.locator('#contents-labels')).not_to_be_checked()
        expect(tree).to_be_empty()
        tab.locator('[type=number]').fill('1001')
        tab.locator('[type=number]').press('Enter')
        expect(tab.locator('text')).to_have_text('Last')
        expect(tab.locator('svg')).to_have_count(1)
        tab.locator('#previous').click()
        expect(tab.locator('output')).to_have_text('Page 1000 of 1001')

        # Request pages on demand, interleave random access and cancel a queue.
        assert tab.evaluate("""async bytes=>{
            const {openAfp}=await import('/index.mjs')
            const handle=await openAfp(new Blob([new Uint8Array(bytes)]))
            try {
                const shown=[]
                for await(const svg of handle.pages(1000,1001)) shown.push(svg.querySelector('text').textContent)
                if(shown.join()!=='First,Last') return false
                for(const bounds of [[0,2],[5,4],[1,1002],[1,1.5]]) {
                    if(!await handle.pages(...bounds).next().then(()=>false,e=>e instanceof RangeError)) return false
                }
                const pair=await Promise.all([handle.page(1001),handle.printSvg(1)])
                if(pair[0].querySelector('text').textContent!=='Last'||!pair[1].includes('First')) return false
                const jobs=Array.from({length:64},()=>handle.printSvg(1))
                handle.close()
                return (await Promise.allSettled(jobs)).every(r=>r.status==='rejected'&&r.reason.name==='AbortError')
            } finally { handle.close() }
        }""",list(big))

        # Cross a read-ahead boundary inside a page, then seek back across it.
        middle = page('Across')
        offset = middle.index(field('d3a89b'))
        padded = middle[:offset] + field('d3eeee', bytes(8000))*36 + middle[offset:]
        load(field('d3a8a8') + page('Before') + padded + page('After') + field('d3a9a8'), 'Page 1 of 3')
        for action,title in [('next','Across'),('next','After'),('previous','Across'),('previous','Before')]:
            tab.locator('#'+action).click()
            expect(tab.locator('text')).to_have_text(title)

        load(rotated_overlay(), 'Page 1 of 1')
        expect(tab.locator('svg g[transform] line')).to_have_count(1)
        assert tab.locator('svg g[transform] line').evaluate('''line => {
            const point = new DOMPoint(line.x1.baseVal.value, line.y1.baseVal.value)
            const p = point.matrixTransform(line.parentNode.transform.baseVal.consolidate().matrix)
            return Math.abs(p.x - 24) < .001 && Math.abs(p.y - 32.4) < .001
        }''')
        name = 'SEGMENT1'.encode('cp500')
        commands = bytes.fromhex('210400000000810400640064')
        graphics = (field('d3a8bb') + field('d3a8c7')
                    + field('d3a66b', bytes.fromhex('034301084b000009600960094c02000064000064'))
                    + field('d3ac6b', bytes.fromhex('011700000000000000002d000000000000000000002d0000'))
                    + field('d3a6bb', bytes.fromhex('f612400000000960096000000000006400000064'))
                    + field('d3a9c7') + field('d3eebb',bytes.fromhex('700cf0f0f0f10000000c00000000')+commands)
                    + field('d3a9bb'))
        segment = field('d3a85f',name) + graphics + field('d3a95f',name)
        with_segment = (field('d3a8a8') + page('Segment')[:-9]
                        + field('d3af5f',name + bytes.fromhex('00009600012c')) + field('d3a9af') + field('d3a9a8'))
        tab.locator('#resources').set_input_files(dict(name='segment.afp',mimeType='application/octet-stream',
                                                       buffer=segment))
        load(with_segment,'Page 1 of 1')
        expect(tab.locator('svg g > path')).to_have_count(1)
        assert tab.locator('svg g > path').evaluate('''p => {
            const m = p.parentNode.transform.baseVal.consolidate().matrix
            const c = p.parentNode.parentNode.getAttribute('clip-path')
            return m.e===36 && m.f===72 && !!document.querySelector(c.slice(4,-1))
        }''')
        load(with_segment,'Unknown page segment')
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
        load(unicode_file(collection=True), 'Page 1 of 1')
        expect(tab.locator('text')).to_have_count(2)
        expect(tab.locator('text').last).to_contain_text('é')
        assert tab.evaluate('''() => {
            const [arabic, continued] = document.querySelectorAll('text')
            const families = arabic.getAttribute('font-family').split(',')
            const ctx = document.createElement('canvas').getContext('2d')
            ctx.font = '18px ' + families.join(',')
            const joined = ctx.measureText('سلام').width
            const separate = Array.from('سلام', char => ctx.measureText(char).width).reduce((a,b) => a+b)
            return families.length === 2 && families.every(name => [...document.fonts].some(f => f.family === name))
                && Math.abs(joined - arabic.getComputedTextLength()) < 1 && Math.abs(joined - separate) > 1
                && Math.abs(Number(continued.getAttribute('x')) + continued.getComputedTextLength() - 216) < 1
        }''')
        load(unicode_file(True), 'restricted')
        load(foca(), 'Page 1 of 1')
        expect(tab.locator('image')).to_have_count(2)
        assert tab.evaluate('''async () => {
            const img = new Image()
            img.src = document.querySelector('image').getAttribute('href')
            await img.decode()
            const ctx = document.createElement('canvas').getContext('2d')
            ctx.drawImage(img, 0, 0)
            return ctx.getImageData(0,0,2,1).data.join(',') === '0,0,0,255,0,0,0,0'
        }''')
        load(foca(double=True,short=True), 'Truncated double-byte')
        for fixture in [foca(sections=True), foca(double=True)]:
            load(fixture, 'Page 1 of 1')
            expect(tab.locator('image')).to_have_count(2)
        for fixture in [foca(True), foca(True,True)]:
            load(fixture, 'Page 1 of 1')
            expect(tab.locator('path')).to_have_count(2)
            expect(tab.locator('image')).to_have_count(0)
            assert tab.evaluate("document.querySelector('path').getBBox().width > 10")
        tab.get_by_text('Mixed EBCDIC text', exact=True).click()
        tab.locator('#single').fill('2')
        tab.locator('#double').fill('3')
        load(foca(mixed=[b'A\x0eB',b'A\x0fAZ']), 'Page 1 of 1')
        assert tab.locator('g[aria-label]').evaluate_all("els=>els.map(e=>e.getAttribute('aria-label'))")==['&<','u\u0308🚀','&<','?']
        expect(tab.locator('image')).to_have_count(4)
        interrupted = foca(mixed=[b'\x0eB',b'A\x0f'])
        last = field('d3ee9b',bytes.fromhex('2bd304da410f'))
        load(interrupted.replace(last,field('d3ee9b',bytes.fromhex('2bd304c60064'))+last), 'Incomplete mixed FOCA character')
        load(foca(mixed=[b'\x0eB']), 'Incomplete mixed FOCA character')
        load(foca(mixed=[b'\x0eBA']), 'Missing FOCA shift-in')
        load(foca(mixed=[b'\x0f']), 'Invalid FOCA shift')
        tab.locator('#single').fill('')
        tab.locator('#double').fill('')
        tab.get_by_text('Mixed EBCDIC text', exact=True).click()
        load(unicode_file(explicit=True, bad=True), 'GLC font identifier')
        load(unicode_file(explicit=True), 'Page 1 of 1')
        expect(tab.locator('path')).to_have_count(2)
        expect(tab.locator('image')).to_have_count(0)
        assert tab.evaluate('''() => {
            const [a,b] = [...document.querySelectorAll('path')].map(e=>e.ownerSVGElement.getCTM().inverse().multiply(e.getCTM()))
            return Math.abs(b.e-a.e-24) < 0.1 && a.f===b.f
        }''')
        for angle in [90,270]:
            load(unicode_file(angle=angle,custom=vertical_font()), 'Page 1 of 1')
            expect(tab.locator('text')).to_have_count(1)
            assert tab.evaluate('''() => {
                const run = document.querySelector('text')
                return getComputedStyle(run).writingMode === 'vertical-rl'
                    && Math.abs(run.getComputedTextLength()-43.2)<1 && run.getBBox().height>run.getBBox().width
            }''')
        boxes = Path('target/boxes.ttf').read_bytes()
        for explicit in [False, True]:
            results = tab.evaluate('''async bytes => {
                const {openAfp} = await import('./index.mjs')
                const file = new Blob([new Uint8Array(bytes)])
                const results = []
                for (const palette of [0,1]) {
                    const handle = await openAfp(file,{variations:{wdth:100+100*palette},palette})
                    const svg = await handle.page(1)
                    document.body.append(svg)
                    try {
                        const text = svg.querySelector('text')
                        if (text) {
                            results.push([text.getComputedTextLength(),getComputedStyle(text).fontPalette])
                        } else {
                            const path = svg.querySelector('path')
                            const ctx = document.createElement('canvas').getContext('2d')
                            ctx.translate(0,20)
                            ctx.fillStyle = path.getAttribute('fill')
                            ctx.fill(new Path2D(path.getAttribute('d')))
                            results.push([path.getBBox().width,...ctx.getImageData(3,10,1,1).data])
                        }
                    } finally { svg.remove(); handle.close() }
                }
                return results
            }''', list(unicode_file(custom=boxes,explicit=explicit)))
            first, second = results
            assert second[0] > 1.6*first[0], results
            if explicit:
                assert first[1:] == [255,0,0,255] and second[1:] == [0,255,0,255], results
            else:
                assert second[1].startswith('--afp'), results
        load(unicode_file(custom=Path('target/solid.ttf').read_bytes(),explicit=True),'Page 1 of 1')
        expect(tab.locator('path')).to_have_count(2)
        expect(tab.locator('path').first).to_have_attribute('fill','#0000ff')
        expect(tab.locator('image')).to_have_count(0)
        for font, glyph in [('gradients',1),('gradients',2),('paint',1),('paint',2),('clip',1)]:
            load(unicode_file(custom=Path('target/'+font+'.ttf').read_bytes(),explicit=True,glyph=glyph),'Page 1 of 1')
            expect(tab.locator('image')).to_have_count(2)
            href = tab.locator('image').first.get_attribute('href')
            assert href.startswith('data:image/svg+xml;base64,')
            from base64 import b64decode
            xml = b64decode(href.split(',')[1])
            assert b'<clipPath' in xml and b'<image' not in xml
            if font=='gradients': assert (b'<linearGradient' if glyph==1 else b'<radialGradient') in xml
            samples = tab.evaluate('''async () => {
                const img = new Image()
                img.src = document.querySelector('image').getAttribute('href')
                await img.decode()
                const ctx = document.createElement('canvas').getContext('2d')
                ctx.drawImage(img,0,0)
                return [[3,25],[14,25],[25,25],[3,5]].map(([x,y])=>[...ctx.getImageData(x,y,1,1).data])
            }''')
            left, center, right, upper = samples
            if font=='clip':
                assert left[3]==0 and center[3]==255 and right[3]==0, samples
                continue
            assert all(p[3]==255 for p in samples), samples
            if font=='gradients' and glyph==1:
                assert left[0]>210 and right[2]>210, samples
            elif font=='gradients':
                assert center[0]>220 and left[2]>150, samples
            elif glyph==1:
                assert abs(right[2]-left[2])>100, samples
            else:
                assert left[0]<5 and upper[0]>210 and right[2]>210, samples
        check_vector_gradients(tab,load)
        check_composites(tab)
        load(compressed(True), 'Invalid JPEG')
        load(compressed(), 'Page 1 of 1')
        expect(tab.locator('image')).to_have_count(4)
        assert tab.evaluate('''async () => {
            const ctx = document.createElement('canvas').getContext('2d')
            for (const [i, node] of [...document.querySelectorAll('image')].entries()) {
                const img = new Image()
                img.src = node.getAttribute('href')
                await img.decode()
                ctx.drawImage(img, 0, 0)
                const pixels = ctx.getImageData(0,0,8,2).data
                if (i === 0) {
                    if (Math.abs(pixels[0]-224)>3 || Math.abs(pixels[1]-40)>3) return false
                } else for (let j=0;j<16;j++) if (pixels[4*j] !== (j%8 < 4 ? 255 : 0)) return false
            }
            return true
        }''')
        tab.locator('#cancel').click()
        expect(tab.locator('svg')).to_have_count(0)
        assert not requests
        browser.close()
    server.shutdown()
