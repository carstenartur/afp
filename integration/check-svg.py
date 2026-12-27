"""Local cross-project check. Supply the JavaPostScript target/browser directory."""
import base64
import io
import os
from pathlib import Path
import subprocess
import sys
from PIL import Image, ImageChops, ImageStat
from playwright.sync_api import sync_playwright

viewer = Path(__file__).resolve().parents[1] / 'target/viewer'
ps = Path(sys.argv[1])
assets = {p.name:p for p in (viewer/'preview.mjs', viewer/'preview.wasm', viewer/'preview-runtime.mjs',
                             ps/'postscript.js', ps/'postscript.wasm', ps/'classes.wasm-runtime.js')}
program = """1 0 0 setrgbcolor 6 6 24 24 rectfill showpage
gsave 12 12 48 48 rectclip 36 36 translate 20 rotate
0 0 1 setrgbcolor -27 -14 54 28 rectfill grestore showpage"""
ref = subprocess.run(['gs','-q','-dSAFER','-dNOPAUSE','-dBATCH','-dFIXEDMEDIA','-sDEVICE=ppmraw',
                      '-r600','-g600x600','-dGraphicsAlphaBits=4','-dTextAlphaBits=4','-sOutputFile=-','-'],
                     input=program.encode(),capture_output=True,check=True).stdout
images = []
for _ in range(2):
    if not ref.startswith(b'P6\n'): raise ValueError('Missing Ghostscript frame')
    ref = ref.split(b'600 600\n255\n',1)[1]
    images.append(Image.frombytes('RGB',(600,600),ref[:1080000]))
    ref = ref[1080000:]
assert not ref

def deliver(route):
    key = route.request.url.split('/')[-1]
    if not key:
        route.fulfill(body='<html></html>',content_type='text/html')
    elif key in assets:
        route.fulfill(path=assets[key],content_type='application/wasm' if key.endswith('.wasm') else 'text/javascript')
    else:
        route.abort()

with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    baseline = None
    for wasm in (False,True):
        page=browser.new_page()
        page.route('**/*',deliver)
        page.goto('https://test.invalid/')
        result=page.evaluate("""async ([wasm,program,data,cp])=>{
            let afp,ps
            if(wasm){
                const {load}=await import('/preview-runtime.mjs')
                afp=(await load('/preview.wasm')).exports
                await import('/classes.wasm-runtime.js')
                ps=(await TeaVM.wasmGC.load('/postscript.wasm')).exports
            } else {
                afp=await import('/preview.mjs')
                ps=await import('/postscript.js')
            }
            const outputs=[]
            const count=ps.renderPortableSvg(program,100000,72,72,(n,svg)=>{
                if(n!==outputs.length+1)throw Error('Incorrect order')
                outputs.push(svg)
            })
            if(count!==2 || outputs.length!==2)throw Error('PostScript count')
            const input=Uint8Array.from(atob(data),c=>c.charCodeAt(0))
            const call=(fn,...args)=>new Promise((resolve,reject)=>
                fn(...args,(error,value)=>error?reject(Error(error)):resolve(value)))
            const pages=await call(afp.openDocument,(start,len)=>input.subarray(start,start+len),
                0,null,()=>'',()=>6,null,()=>false,null,null,null)
            if(+pages!==2)throw Error('AFP count')
            for(let n=1;n<=2;n++){
                const svg=await call(afp.renderPortableSvg,n,cp,new Uint8Array(256),1,false)
                if(!svg.includes('data:image/png;base64,'))throw Error('Missing PNG')
                outputs.push(svg)
            }
            const rasters=outputs.slice(2).map(svg=>new DOMParser().parseFromString(svg,'image/svg+xml')
                .querySelector('image').getAttribute('href').split(',')[1])
            const frames=await Promise.all(outputs.map(async (svg,i)=>{
                const img=new Image()
                img.src=URL.createObjectURL(new Blob([svg],{type:'image/svg+xml'}))
                await img.decode()
                const canvas=document.createElement('canvas')
                canvas.width=i<2?600:400
                canvas.height=i<2?600:360
                const ctx=canvas.getContext('2d')
                ctx.fillStyle='white'
                ctx.fillRect(0,0,canvas.width,canvas.height)
                ctx.drawImage(img,0,0,canvas.width,canvas.height)
                URL.revokeObjectURL(img.src)
                return canvas.toDataURL().split(',')[1]
            }))
            return {frames,rasters}
        }""",[wasm,program,base64.b64encode((viewer/'samples/reise.afp').read_bytes()).decode(),
              bytes(range(256)).decode('cp500')])
        frames=[Image.open(io.BytesIO(base64.b64decode(raw))).convert('RGB') for raw in result['frames']]
        assert len(frames)==4
        for i,image in enumerate(frames[:2]):
            mae=sum(ImageStat.Stat(ImageChops.difference(image,images[i])).mean)/(3*255)
            ink=sum(ImageStat.Stat(ImageChops.invert(images[i])).mean)/(3*255)
            assert mae<=.02 and mae<=.2*ink and ImageChops.invert(image).getbbox()
            print('Wasm' if wasm else 'JS',i+1,mae,mae/ink)
        reference=Image.open(viewer/'samples/reise.png').convert('RGB')
        for image,raw in zip(frames[2:],result['rasters'],strict=True):
            raster=Image.open(io.BytesIO(base64.b64decode(raw))).convert('RGB')
            assert raster.size==reference.size and not ImageChops.difference(raster,reference).getbbox()
            for x,y in [(10,10),(288,51),(300,150),(60,110)]:
                assert image.getpixel((x,y))==reference.getpixel((2*x,2*y))
        assert ImageChops.difference(frames[2],frames[3]).getbbox()
        if baseline:
            for a,b in zip(baseline,frames,strict=True):
                assert not ImageChops.difference(a,b).getbbox()
        baseline=frames
        page.close()
    browser.close()
    print('Four SVG pages, JS and Wasm pixels match')
