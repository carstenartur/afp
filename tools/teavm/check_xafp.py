"""Offline full-document check. See docs/external-afp-corpus.md for the pinned inputs."""
import os
import sys
from pathlib import Path
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from tempfile import TemporaryDirectory
import numpy as np
from PIL import Image
from playwright.sync_api import sync_playwright
from check_large_graphics import java, sources


references={
    'fillet.AFP': (15,'305b20bad528e79d051ea06416bf413c5c40c115a39be84e3953332fa1cac642'),
    '_provini.afp': (238,'43b6d4c5be5abe4467448dd89d5ac2c1715115cb0101576a805cc28a03bd344f'),
    '_provini (1).afp': (112,'38d2fe5fa039b69dc04b9467c799da35c7991dd0ab14b2562043dac23ede4688'),
}


def ink(file, size):
    with Image.open(file) as im:
        return np.asarray(im.convert('L').resize(size,Image.Resampling.LANCZOS)) < 192


def overlap(a,b):
    union=(a|b).sum()
    return (a&b).sum()/union if union else 1.0


def compare(pw,url,source,tmp,shared):
    count,digest=sources[source.name]
    assert sha256(source.read_bytes()).hexdigest()==digest
    rows=java('XafpPages',source,tmp,options=['-Xmx256m']).splitlines()
    assert len(rows)==count
    # Finish the JVM pass before starting Chromium on memory-constrained hosts.
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    try:
        page=browser.new_page(viewport={'width':1050,'height':1200})
        page.goto(url)
        compare_browser(page,source,tmp,count,rows,shared)
    finally:
        browser.close()


def compare_browser(page,source,tmp,count,rows,shared):
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(source)
    assert page.evaluate("""async sharedPhotos => {
        const {openAfp}=await import('/index.mjs')
        window.doc=await openAfp(document.querySelector('input').files[0],{gocaNormalWidthPt:0.4,sharedPhotos})
        return doc.pageCount
    }""",shared)==count
    scores=[]
    baseline=sha256()
    total=0
    for n,row in enumerate(rows,1):
        w,h,marks,images=map(int,row.split())
        actual,paths=page.evaluate("""async ([n,w,h])=>{
            const svg=await doc.page(n)
            svg.style.width=w+'px'
            svg.style.height=h+'px'
            document.querySelector('main').replaceChildren(svg)
            const ids=new Set([...svg.querySelectorAll('defs path[id]')].map(p=>'#'+p.id))
            for(const use of svg.querySelectorAll('use')) {
                if(!ids.has(use.getAttribute('href'))) throw new Error('Dangling glyph reference')
            }
            return [svg.querySelectorAll('image').length,
                    svg.querySelectorAll('use,path,line,rect,text').length-ids.size]
        }""",[n,w,h])
        assert actual==images and bool(paths)==(marks>images),(source,n,row,actual,paths)
        total+=images
        if n<=15:
            ref=source.parent/source.stem/'baseline'/f'{source.stem}-{n}.jpg'
            baseline.update(ref.read_bytes())
            shot=tmp/'browser.png'
            page.locator('main > svg').screenshot(path=shot)
            a,b,c=[ink(file,(w,h)) for file in (tmp/f'{n}.png',shot,ref)]
            scores.append([overlap(a,c),overlap(b,c),overlap(a,b)])
            print(source.name,n,' '.join(f'{v:.4f}' for v in scores[-1]))
    if count>100:
        page.evaluate("""async ()=>{
            const a=await doc.page(1), b=await doc.page(1)
            const id=a.querySelector('use')?.getAttribute('href')
            if(!id || id===b.querySelector('use')?.getAttribute('href')) throw new Error('Page ID collision')
            const print=new DOMParser().parseFromString(await doc.printSvg(1),'image/svg+xml')
            const href=print.querySelector('use')?.getAttributeNS('http://www.w3.org/1999/xlink','href')
            if(!href || !print.getElementById(href.slice(1))) throw new Error('Lost print outline')
        }""")
    page.evaluate("""async shared=>{
        const svg=await doc.page(1)
        const photo=svg.querySelector('image[href^="blob:"]')
        if (!!photo!==shared) throw new Error('Unexpected image mode')
        const print=await doc.printSvg(1)
        if (!print.includes('data:image/jpeg;base64,') || print.includes('blob:') || print.includes('data-afp-photo'))
            throw new Error('Print references a temporary resource')
        const url=photo?.getAttribute('href')
        doc.close()
        if (url && await fetch(url).then(()=>true,()=>false)) throw new Error('Photo leaked after close')
    }""",shared)
    assert (total,baseline.hexdigest())==references[source.name]
    assert np.min(scores)>.35 and np.min(np.median(scores,axis=0))>.65
    print(source.name,count,'pages',total,'images, median IoU Java/reference browser/reference Java/browser',
          np.median(scores,axis=0))


if __name__=='__main__':
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server, sync_playwright() as pw:
        Thread(target=server.serve_forever,daemon=True).start()
        url='http://127.0.0.1:%d/'%server.server_port
        for name in sources:
            with TemporaryDirectory() as tmp:
                compare(pw,url,Path(sys.argv[1])/name,Path(tmp),'--shared-photos' in sys.argv[2:])
        server.shutdown()
