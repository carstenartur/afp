# SPDX-License-Identifier: MIT
"""Exercise the PPML document picker and the API from the packed npm module."""
from base64 import b64encode
from io import BytesIO
from struct import pack
from zipfile import ZipFile, ZIP_DEFLATED
from zlib import compress, crc32


def sample():
    # Build a red pixel independently of the Java writer. Exercise a nonzero
    # trim origin, inherited design, view, scoped occurrence and page label.
    def chunk(tag, data):
        return pack('>I', len(data)) + tag + data + pack('>I', crc32(tag + data))

    png = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', pack('>IIBBBBB', 1, 1, 8, 2, 0, 0, 0))
           + chunk(b'IDAT', compress(bytes([0, 255, 0, 0]))) + chunk(b'IEND', b''))
    manifest = """<PPML xmlns="urn://www.podi.org/ppml/ppml3" Version="3.0">
      <CONFORMANCE Subset="Example" Level="A"/>
      <PAGE_DESIGN TrimBox="10 10 110 110"/>
      <JOB DocumentCount="2">
        <REUSABLE_OBJECT>
          <OBJECT Class="variable" Position="5 6">
            <SOURCE Dimensions="20 10" Format="image/png"><EXTERNAL_DATA Src="tile.png"/></SOURCE>
          </OBJECT>
          <OCCURRENCE_LIST><OCCURRENCE Scope="DocSet" Name="tile">
            <VIEW><TRANSFORM Matrix="1 0 0 1 4 5"/></VIEW>
          </OCCURRENCE></OCCURRENCE_LIST>
        </REUSABLE_OBJECT>
        <DOCUMENT Label="A"><PAGE><MARK Position="11 19"><OCCURRENCE_REF Ref="tile"/></MARK></PAGE></DOCUMENT>
        <DOCUMENT Label="B"><PAGE Label="Back"><MARK Position="21 29"><OCCURRENCE_REF Ref="tile"/></MARK></PAGE></DOCUMENT>
      </JOB>
    </PPML>"""
    buf = BytesIO()
    with ZipFile(buf, 'w', ZIP_DEFLATED) as package:
        package.writestr('job.ppml', manifest)
        package.writestr('tile.png', png)
    return manifest, png, buf.getvalue()


def check_ppml(tab, url):
    from playwright.sync_api import expect
    manifest, png, package = sample()
    tab.goto(url)
    picker = tab.locator('#ppml-file')
    status = tab.locator('output')
    tab.locator('#ppml summary').click()
    picker.set_input_files(dict(name='sample.zip', mimeType='application/zip', buffer=package))
    expect(status).to_have_text('Page 1 of 2')
    expect(tab.locator('#export')).to_be_hidden()
    expect(tab.locator('#contents-toggle')).to_be_hidden()
    expect(tab.locator('main svg image')).to_have_count(1)
    tab.locator('#ppml-document').select_option('2')
    expect(status).to_have_text('Page 2 of 2')
    expect(tab.locator('#ppml-page')).to_contain_text('Back')
    tab.locator('#previous').click()
    expect(status).to_have_text('Page 1 of 2')
    expect(tab.locator('#ppml-document')).to_have_value('1')
    tab.locator('#cancel').click()
    expect(tab.locator('#ppml-index')).to_be_hidden()
    expect(tab.locator('main')).to_be_empty()
    picker.set_input_files([dict(name='sample.xml', mimeType='application/xml', buffer=manifest.encode()),
                            dict(name='tile.png', mimeType='image/png', buffer=png)])
    expect(status).to_have_text('Page 1 of 2')
    # Measure geometry in page coordinates, independent of the screen and zoom.
    assert tab.locator('main svg').evaluate("""svg => {
      const m = svg.getScreenCTM().inverse().multiply(svg.querySelector('image').getScreenCTM())
      return [m.a,m.b,m.c,m.d,m.e,m.f].map(Math.round)
    }""") == [1, 0, 0, 1, 10, 70]
    tab.locator('#cancel').click()

    tab.evaluate("""async ([xml,png,zip]) => {
      const {openPpml} = await import(new URL('index.mjs',location.href).href)
      const data = '<INTERNAL_DATA Encoding="Base64">'+png+'</INTERNAL_DATA>'
      const source = xml.replace('<EXTERNAL_DATA Src="tile.png"/>',data)
      const open = text => openPpml(new Blob([text]))
      async function reject(operation) {
        try { await operation() } catch { return }
        throw Error('Expected PPML rejection')
      }
      const packageBytes = Uint8Array.from(atob(zip),c=>c.charCodeAt(0))
      packageBytes[30] ^= 1
      await reject(()=>open(packageBytes))
      const controller = new AbortController()
      const cancelled = await openPpml(new Blob([source]),{signal:controller.signal})
      controller.abort()
      await reject(()=>cancelled.page(1))
      const doc = await open(source)
      if (doc.pageInfo(2).documentLabel !== 'B' || doc.pageInfo(1).width !== 100) throw Error('Incorrect PPML index')
      await doc.page(1)
      await reject(()=>doc.page(0))
      doc.close()
      await reject(()=>doc.page(2))
      const blank = await open(source.replace(data,'<INTERNAL_DATA/>'))
      if ((await blank.page(1)).querySelector('image')) throw Error('Empty variable left a mark')
      blank.close()
      await reject(()=>open(source.replace(data,'')))
      await reject(()=>open(source.replace('Subset="Example"','')))
      await reject(()=>open(source.replace('<JOB ','<CONFORMANCE Subset="Late"/><JOB ')))
      for (const media of ['application/pdf','application/postscript','application/vnd.ibm.modcap','image/tiff']) {
        const job = await open(source.replace('image/png',media))
        if (job.pageInfo(1).formats[0] !== media) throw Error('Incorrect PPML format')
        await reject(()=>job.page(1))
        job.close()
      }
      for (const bad of [xml, '<!DOCTYPE PPML>'+source, source.replace('DocSet','Page'),
          source.replace('image/png','text/html'),source.replace('0 110 110"','0 110 110" BleedBox="0 0 90 90"'),
          source.replace('DocumentCount="2"','DocumentCount="3"'), source.replace('Ref="tile"','Ref="other"'),
          xml.replace('tile.png','../tile.png'),xml.replace('tile.png','https://invalid.example/asset')]) {
        await reject(()=>open(bad))
      }
    }""", [manifest, b64encode(png).decode(), b64encode(package).decode()])
