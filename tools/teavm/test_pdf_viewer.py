"""Exercise the local viewer and verify ordinary and archival downloads."""
from functools import partial
from http.server import SimpleHTTPRequestHandler,ThreadingHTTPServer
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import sys
from threading import Thread
import fitz
from playwright.sync_api import sync_playwright,expect
from check_pdf import validate


handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
font,icc,vera=sys.argv[1:]
with TemporaryDirectory() as tmp,ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
    Thread(target=server.serve_forever,daemon=True).start()
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    page=browser.new_page()
    page.goto('http://127.0.0.1:%d/'%server.server_port)
    page.locator('#document').set_input_files('target/consumer/samples/reise.afp')
    expect(page.locator('output')).to_have_text('Page 1 of 2',timeout=30000)
    page.locator('#export summary').click()
    page.locator('#pdf').click()
    expect(page.locator('#pdf-status')).to_contain_text('TrueType')
    page.locator('#pdf-font').set_input_files(font)
    for archive in (False,True):
        if archive:
            page.locator('#pdf-icc').set_input_files(icc)
        with page.expect_download() as download:
            page.locator('#pdf').click()
        dest=Path(tmp)/download.value.suggested_filename
        download.value.save_as(dest)
        with fitz.open(dest) as doc:
            assert len(doc)==2 and not doc.is_repaired
            assert 'HANNOVER HBF' in doc[0].get_text() and 'HAMBURG HBF' in doc[1].get_text()
            assert bool(doc.get_xml_metadata())==archive
    page.locator('#next').click()
    expect(page.locator('output')).to_have_text('Page 2 of 2')
    with page.expect_download() as download:
        page.evaluate("""async()=>{
            const {openAfp}=await import('/index.mjs')
            const file=await (await fetch('/samples/reise.afp')).blob()
            const handle=await openAfp(file)
            try {
                for (const range of [{first:0},{last:3},{first:2,last:1}]) {
                    if(!await handle.pdf(range).then(()=>false,e=>e instanceof RangeError))
                        throw new Error('Bad PDF range accepted')
                }
                const font=new Uint8Array(await document.querySelector('#pdf-font').files[0].arrayBuffer())
                const data=await handle.pdf({font,first:2,last:2})
                const a=document.createElement('a')
                a.href=URL.createObjectURL(data)
                a.download='last.pdf'
                a.click()
            } finally { handle.close() }
        }""")
    last=Path(tmp)/'last.pdf'
    download.value.save_as(last)
    with fitz.open(last) as doc:
        assert len(doc)==1 and '02/02' in doc[0].get_text()
    browser.close()
    server.shutdown()
    validate(vera,dest)
