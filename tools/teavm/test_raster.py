"""Render a 300 dpi PTOCA rule into a one-pixel-per-source-unit target."""
from functools import partial
from http.server import SimpleHTTPRequestHandler,ThreadingHTTPServer
import os
from threading import Thread
from playwright.sync_api import sync_playwright


def field(tag,data=b''):
    return b'\x5a'+(8+len(data)).to_bytes(2,'big')+bytes.fromhex(tag)+bytes(3)+data


rule=bytes.fromhex('2bd304c7000a04d3001407e40064000a00')
doc=(field('d3a8a8')+field('d3a8af')+field('d3a8c9')+
     field('d3a6af',bytes.fromhex('00000bb80bb80000c8000064000000'))+
     field('d3a9c9')+field('d3a89b')+field('d3ee9b',rule)+field('d3a99b')+
     field('d3a9af')+field('d3a9a8'))
handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
    Thread(target=server.serve_forever,daemon=True).start()
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    page=browser.new_page()
    page.goto('http://127.0.0.1:%d/'%server.server_port)
    for runtime in ['js','wasm']:
        result=page.evaluate("""async ([runtime,bytes])=>{
        const {openAfp}=await import('./index.mjs')
        const doc=await openAfp(new Blob([new Uint8Array(bytes)]),{runtime})
        if(doc.runtime!==runtime)throw Error('Incorrect AFP runtime')
        try {
            const image=await doc.raster(1,200,100,{strict:true})
            if(!(image instanceof ImageData))throw Error('Missing ImageData')
            for(let y=0;y<100;y++)for(let x=0;x<200;x++){
                const k=4*(y*200+x)
                const expected=x>=10&&x<110&&y>=20&&y<30?0:255
                const pixel=image.data.slice(k,k+4)
                if(pixel[3]!==255||pixel.slice(0,3).some(c=>c!==expected))
                    throw Error('Pixel mismatch '+x+' '+y+' '+pixel)
            }
            const png=await doc.rasterFile(1,200,100,'png',13)
            const decoded=await createImageBitmap(png)
            const ctx=new OffscreenCanvas(200,100).getContext('2d')
            ctx.drawImage(decoded,0,0)
            decoded.close()
            if(ctx.getImageData(0,0,200,100).data.some((v,i)=>image.data[i]!==v))
                throw Error('PNG differs from RGBA')
            const pdf=await doc.rasterFile(1,200,100,'pdf',13)
            if(!(await pdf.text()).includes('/Subtype /Image')) throw Error('Missing PDF image')
            let end=0
            for await(const band of doc.rasterBands(1,200,100,13)){
                if(band.top!==end || band.image.data.some((v,i)=>image.data[800*end+i]!==v))
                    throw Error('Band mismatch')
                end+=band.image.height
            }
            if(end!==100) throw Error('Missing rows')
            try { await doc.raster(1,3000,3000); return false }
            catch(e){ if(!(e instanceof RangeError)) throw e }
            return !!(await doc.page(1)).querySelector('line,path')
        } finally {doc.close()}
        }""", [runtime,list(doc)])
        assert result
        # Alternate pages at the same dimensions, with a partial final block and strip.
        first=doc[9:-9]
        second=first.replace(rule,rule.replace(bytes.fromhex('d30014'),bytes.fromhex('d30032')))
        job=doc[:9]+first+second+doc[-9:]
        page.evaluate("""async ([runtime,bytes])=>{
            const {openAfp}=await import('./index.mjs')
            const doc=await openAfp(new Blob([new Uint8Array(bytes)]),{runtime})
            try {
                if(doc.pageCount!==2)throw Error('Missing page')
                for(const number of [1,2,1]){
                    const full=await doc.raster(number,201,101,{strict:true})
                    if(full.data[4*(201*24+40)]!==(number===1?0:255) ||
                       full.data[4*(201*54+40)]!==(number===2?0:255))
                        throw Error('Wrong page')
                    let end=0
                    for await(const {top,image} of doc.rasterBands(number,201,101,13)){
                        if(top!==end || image.data.some((v,i)=>full.data[4*201*end+i]!==v))
                            throw Error('Stale or incomplete band')
                        end+=image.height
                    }
                    if(end!==101)throw Error('Incomplete page')
                }
            }finally{doc.close()}
        }""",[runtime,list(job)])
    if os.getenv("RASTER_600"):
        # 300 dpi page description. The 100x10 rule becomes 200x20 at 600 dpi.
        large=doc.replace(bytes.fromhex("0000c8000064"),bytes.fromhex("0009b0000db4"))
        print("AFP 4960x7016 ms",page.evaluate("""async bytes=>{
            const {openAfp}=await import('./index.mjs')
            const doc=await openAfp(new Blob([new Uint8Array(bytes)]))
            try {
                const start=performance.now()
                let end=0
                for await(const {top,image} of doc.rasterBands(1,4960,7016,128)){
                    if(top!==end || image.data[4*4960*40+100] !== (top===0?0:255))
                        throw Error('Bad output strip '+top)
                    end+=image.height
                }
                if(end!==7016) throw Error('Missing rows')
                return performance.now()-start
            } finally {doc.close()}
        }""",list(large)))
    browser.close()
    server.shutdown()
