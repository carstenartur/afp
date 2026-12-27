"""Measure shared raster coverage and optionally compare matching JVM PDF exports."""
import argparse
import base64
from functools import partial
from http.server import SimpleHTTPRequestHandler,ThreadingHTTPServer
import os
from pathlib import Path
from threading import Thread
from playwright.sync_api import sync_playwright

parser=argparse.ArgumentParser()
parser.add_argument('files',nargs='+',type=Path)
parser.add_argument('--pdf-dir',type=Path)
args=parser.parse_args()
if args.pdf_dir:
    import fitz
    import numpy as np


def compare(reference,number,png):
    page=reference[number-1]
    ref=page.get_pixmap(matrix=fitz.Matrix(600/page.rect.width,800/page.rect.height))
    image=fitz.Pixmap(base64.b64decode(png))
    assert (ref.width,ref.height)==(image.width,image.height)==(600,800)
    def rgb(p):
        return np.frombuffer(p.samples,np.uint8).reshape(-1,p.n)[:,:3].astype(np.int16)
    return float(np.mean(np.abs(rgb(ref)-rgb(image))))


def check(tab,path):
    tab.locator('input').set_input_files(path)
    count=tab.evaluate("""async ()=>{
        const {openAfp}=await import('./index.mjs')
        window.handle=await openAfp(document.querySelector('input').files[0])
        return handle.pageCount
    }""")
    reference=fitz.open(args.pdf_dir/(path.name+'.pdf')) if args.pdf_dir else None
    strict=blank=0
    reasons={}
    differences=[]
    try:
        if reference:
            assert len(reference)==count
            blank_mismatches=[]
        for number in range(1,count+1):
            result=tab.evaluate("""async ([number,compare])=>{
                let image,reason=''
                try { image=await handle.raster(number,600,800,{strict:true}) }
                catch(error){
                    reason=error.message.split(' (')[0]
                    image=await handle.raster(number,600,800)
                }
                if(image.data.length!==600*800*4)throw Error('Incorrect size')
                const out={reason,blank:!image.data.some(x=>x<255)}
                if(compare){
                    const c=document.createElement('canvas')
                    c.width=image.width
                    c.height=image.height
                    c.getContext('2d').putImageData(image,0,0)
                    out.png=c.toDataURL().split(',')[1]
                    c.width=c.height=0
                }
                return out
            }""",[number,bool(reference)])
            reason=result['reason']
            if reason:
                reasons[reason]=reasons.get(reason,0)+1
            else:
                strict+=1
            blank+=result['blank']
            if reference:
                differences.append(compare(reference,number,result['png']))
                if result['blank'] and differences[-1]!=0:
                    blank_mismatches.append(number)
        print(path.name,count,'pages, shared',strict,'fallback',count-strict,'blank',blank,reasons,flush=True)
        if differences:
            assert not blank_mismatches,blank_mismatches
            print('RGB MAE (0..255)',np.mean(differences),'worst',max(differences),
                  'on page',differences.index(max(differences))+1,flush=True)
    finally:
        tab.evaluate('handle.close()')
        if reference:
            reference.close()


handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
    Thread(target=server.serve_forever,daemon=True).start()
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    for path in args.files:
        page=browser.new_page()
        page.goto('http://127.0.0.1:%d/'%server.server_port)
        page.set_content('<input type=file>')
        check(page,path)
        page.close()
        if args.pdf_dir:
            fitz.TOOLS.store_shrink(100)
    browser.close()
    server.shutdown()
