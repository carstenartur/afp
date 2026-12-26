"""Generate a local 2,176-page job from one pinned xAFP input and stream it in Chromium."""
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from threading import Event, Thread
from time import perf_counter

from playwright.sync_api import sync_playwright
from check_large_graphics import fields, sources
from measure_xafp import sample


def generate(directory, target):
    name='_provini.afp'
    data=(directory/name).read_bytes()
    count,digest=sources[name]
    assert sha256(data).hexdigest()==digest
    offset=0
    for tag,raw in fields(data):
        if tag=='d3a8a8':
            break
        offset+=len(raw)
    assert 0<offset<len(data)
    # Share print-file resources, repeat only complete documents.
    with target.open('wb') as out:
        out.write(data[:offset])
        for _ in range(16):
            out.write(data[offset:])
    return count


def stream(page,target,count):
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(target)
    samples=[]
    stop=Event()
    watcher=Thread(target=sample,args=(stop,samples))
    watcher.start()
    try:
        start=perf_counter()
        total=page.evaluate("""async ()=>{
            const {openAfp}=await import('/index.mjs')
            window.doc=await openAfp(document.querySelector('input').files[0],{sharedPhotos:true})
            window.pages=doc.pages()
            return doc.pageCount
        }""")
        assert total==count*16
        cycle=[]
        for i in range(total):
            row=page.evaluate("""async ()=>{
                const {done,value:svg}=await pages.next()
                if(done)throw new Error('Early EOF')
                document.querySelector('main').replaceChildren(svg)
                return [svg.getAttribute('viewBox'),svg.querySelectorAll('use').length,
                    svg.querySelectorAll('path,line,text').length,
                    [...svg.querySelectorAll('image')].map(img=>{
                        const url=img.getAttribute('href')
                        return url.startsWith('blob:')?url:url.length
                    })]
            }""")
            if i<count:
                cycle.append(row)
            else:
                assert row==cycle[i%count],i
            if (i+1)%count==0:
                print(i+1,round(perf_counter()-start,1),'s',round(samples[-1]/2**20,1),
                      'MiB current',round(max(samples)/2**20,1),'MiB peak',flush=True)
        assert page.evaluate('async ()=> (await pages.next()).done')
        assert page.evaluate("""async ()=>{
            const svg=await doc.page(1)
            const a=svg.querySelector('image[href^="blob:"]').getAttribute('href')
            doc.close()
            return a
        }""") in cycle[0][3]
    finally:
        stop.set()
        watcher.join()


def batch(page,directory):
    """Stress a complete original in a single JavaScript evaluation."""
    file=directory/'_provini (1).afp'
    count,digest=sources[file.name]
    assert sha256(file.read_bytes()).hexdigest()==digest
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(file)
    result=page.evaluate("""async ()=>{
        const {openAfp}=await import('/index.mjs')
        const doc=await openAfp(document.querySelector('input').files[0],{sharedPhotos:true,gocaNormalWidthPt:0.4})
        let chars=0,images=0,n=0
        try {
            for await(const svg of doc.pages()){
                document.querySelector('main').replaceChildren(svg)
                chars+=svg.outerHTML.length
                images+=svg.querySelectorAll('image').length
                n++
            }
            return [n,images,chars]
        } finally { doc.close() }
    }""")
    print(file.name,result)
    assert result[:2]==[count,112] and result[2]>0


if __name__=='__main__':
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with TemporaryDirectory() as tmp, ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
        target=Path(tmp)/'long.afp'
        directory=Path(sys.argv[1])
        Thread(target=server.serve_forever,daemon=True).start()
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        page=browser.new_page()
        page.goto('http://127.0.0.1:%d/'%server.server_port)
        if '--batch' in sys.argv[2:]:
            batch(page,directory)
        else:
            stream(page,target,generate(directory,target))
        browser.close()
        server.shutdown()
