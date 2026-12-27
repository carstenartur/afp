"""Measure one local 600 dpi export run, excluding the verifier and HTTP sink."""
import argparse
import os
import shutil
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory

import psutil
from playwright.sync_api import sync_playwright
from measure_process import ProcessPeaks

parser = argparse.ArgumentParser()
parser.add_argument('project', choices=['afp', 'ps'])
parser.add_argument('runtime', choices=['js', 'wasm'])
parser.add_argument('modules', type=Path)
parser.add_argument('document', type=Path)
parser.add_argument('width', type=int)
parser.add_argument('height', type=int)
parser.add_argument('output', type=Path)
parser.add_argument('--pages', type=int, nargs='+', help='one-based AFP pages')
parser.add_argument('--bands', action='store_true', help='measure RGBA delivery and record per-strip hashes')
parser.add_argument('--rows', type=int, default=128)
args = parser.parse_args()
if args.bands and (args.rows < 1 or args.width < 1 or args.height < 1 or
                   min(args.rows,args.height)*args.width > 4_000_000):
    parser.error('Invalid strip dimensions')
args.output.mkdir(parents=True, exist_ok=False)


class Local(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        page, dot, ext = self.path[1:].partition('.')
        size = int(self.headers['content-length'])
        if not page.isdecimal() or ext not in ('png', 'pdf', 'json') or not 0 < size <= 256 << 20:
            self.send_error(400)
            return
        with (args.output / (page + dot + ext)).open('xb') as sink:
            while size:
                part = self.rfile.read(min(65536, size))
                if not part:
                    raise EOFError('Short export')
                sink.write(part)
                size -= len(part)
        self.send_response(204)
        self.end_headers()


with TemporaryDirectory() as root, sync_playwright() as pw:
    for asset in args.modules.iterdir():
        if asset.suffix in ('.mjs', '.js', '.wasm'):
            shutil.copyfile(asset, Path(root) / asset.name)
    shutil.copyfile(args.document, Path(root) / 'input')
    (Path(root) / 'probe.html').write_text('<!doctype html><title>Local raster export</title>')
    with ThreadingHTTPServer(('127.0.0.1', 0), partial(Local, directory=root)) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        pid = next(p.pid for p in psutil.Process().children(recursive=True)
                   if '--remote-debugging-pipe' in p.cmdline())
        with ProcessPeaks(pid):
            page = browser.new_page()
            page.on('console', lambda message: print(message.text, flush=True))
            page.goto('http://127.0.0.1:%d/probe.html' % server.server_port)
            page.evaluate("""async ([project,runtime,w,h,selected,rows,bands])=>{
                const input=await (await fetch('/input')).blob()
                let count=1,encode,stream
                if(project==='afp'){
                    const {openAfp}=await import('./index.mjs')
                    const doc=await openAfp(input,{runtime})
                    if(doc.runtime!==runtime)throw Error('Incorrect runtime')
                    count=doc.pageCount
                    stream=async function*(i){
                        for await(const part of doc.rasterBands(i,w,h,rows))
                            yield {top:part.top,data:part.image.data}
                    }
                    encode=(i,fmt)=>doc.rasterFile(i,w,h,fmt,rows)
                }else{
                    let mod
                    if(runtime==='js')mod=await import('./postscript.js')
                    else{
                        await import('./classes.wasm-runtime.js')
                        mod=(await TeaVM.wasmGC.load('/postscript.wasm')).exports
                    }
                    const bytes=new Uint8Array(await input.arrayBuffer())
                    let src=''
                    for(let i=0;i<bytes.length;i+=8192)src+=String.fromCharCode(...bytes.subarray(i,i+8192))
                    stream=async function*(){
                        mod.openFirstRaster(src,120000000,w,h,600)
                        try{
                            const rgba=new Uint8ClampedArray(4*w*Math.min(h,rows))
                            for(let top=0;top<h;top+=rows){
                                const n=Math.min(rows,h-top)
                                let offset=0
                                const add=s=>{
                                    for(let k=0;k<s.length;k++)rgba[offset++]=s.charCodeAt(k)
                                }
                                if(mod.copyRasterBand && new Uint8Array(new Uint32Array([1]).buffer)[0]===1){
                                    const words=new Uint32Array(rgba.buffer,0,w*n)
                                    mod.copyRasterBand(w,h,top,n,(i,len,a,b,c,d,e,f,g,h)=>{
                                        words[i]=a;words[i+1]=b;words[i+2]=c;words[i+3]=d
                                        words[i+4]=e;words[i+5]=f;words[i+6]=g;words[i+7]=h
                                        offset+=4*len
                                    })
                                }else if(mod.streamRasterBand)mod.streamRasterBand(w,h,top,n,add)
                                else add(mod.readRasterBand(w,h,top,n))
                                if(offset!==w*n*4)throw Error('Incorrect strip length')
                                yield {top,data:rgba.subarray(0,offset)}
                            }
                        } finally {mod.clearRasterPage()}
                    }
                    encode=(i,fmt)=>{
                        const parts=[]
                        mod.exportRaster(src,1000000,w*.12,h*.12,w,h,rows,fmt==='pdf',s=>{
                            const part=new Uint8Array(s.length)
                            for(let j=0;j<s.length;j++)part[j]=s.charCodeAt(j)
                            parts.push(part)
                        })
                        return new Blob(parts)
                    }
                }
                const pages=selected??Array.from({length:count},(_,i)=>i+1)
                if(pages.some(i=>i<1||i>count))throw Error('Invalid page selection')
                if(bands){
                    for(const i of pages){
                        const hashes=[]
                        let next=0,ms=0,t=performance.now()
                        for await(const {top,data} of stream(i)){
                            ms+=performance.now()-t
                            const n=Math.min(rows,h-next)
                            if(next!==top || data.length!==4*w*n)throw Error('Incorrect band')
                            const hash=await crypto.subtle.digest('SHA-256',data)
                            hashes.push(Array.from(new Uint8Array(hash),v=>v.toString(16).padStart(2,'0')).join(''))
                            next+=n
                            t=performance.now()
                        }
                        if(next!==h)throw Error('Incomplete page')
                        console.log(project,runtime,i,'rgba',ms,hashes.length)
                        const response=await fetch('/'+i+'.json',{method:'POST',body:JSON.stringify(hashes)})
                        if(!response.ok)throw Error('Hash transfer failed')
                    }
                    return
                }
                for(const i of pages)for(const type of ['png','pdf']){
                    const t=performance.now(),blob=await encode(i,type)
                    console.log(project,runtime,i,type,performance.now()-t,blob.size)
                    const response=await fetch('/'+i+'.'+type,{method:'POST',body:blob})
                    if(!response.ok)throw Error('Transfer failed')
                }
            }""", [args.project, args.runtime, args.width, args.height, args.pages, args.rows, args.bands])
        browser.close()
        server.shutdown()
