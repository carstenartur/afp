"""Offline smoke export with the installed consumer. Supply trusted font and ICC inputs."""
from functools import partial
from http.server import SimpleHTTPRequestHandler,ThreadingHTTPServer
import os
from pathlib import Path
import sys
from threading import Thread
from playwright.sync_api import sync_playwright
import fitz


def export(browser,url,source,font,profile,target):
    page=browser.new_page()
    page.goto(url)
    page.set_content('<input type=file multiple>')
    page.locator('input').set_input_files([source,font]+([profile] if profile else []))
    with page.expect_download(timeout=300000) as download:
        count=page.evaluate("""async()=>{
            const {openAfp}=await import('/index.mjs')
            const [file,font,icc]=document.querySelector('input').files
            const doc=await openAfp(file,{gocaNormalWidthPt:0.4,sharedPhotos:true})
            try {
                const blob=await doc.pdf({font:new Uint8Array(await font.arrayBuffer()),
                    srgbProfile:icc?new Uint8Array(await icc.arrayBuffer()):null})
                if(blob.type!=='application/pdf')throw new Error('Bad output type')
                const a=document.createElement('a')
                a.href=URL.createObjectURL(blob)
                a.download='output.pdf'
                a.click()
                return doc.pageCount
            } finally {doc.close()}
        }""")
    download.value.save_as(target)
    page.close()
    with fitz.open(target) as pdf:
        assert len(pdf)==count and not pdf.is_repaired
        print(source.name,count,target.stat().st_size,repr(pdf[0].get_text()[:50]),flush=True)


if __name__=='__main__':
    dest,font,icc,*files=map(Path,sys.argv[1:])
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
        Thread(target=server.serve_forever,daemon=True).start()
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        for source in files:
            export(browser,'http://127.0.0.1:%d/'%server.server_port,source,font,
                   None if str(icc)=='-' else icc,dest/(source.name+'.pdf'))
        browser.close()
        server.shutdown()
