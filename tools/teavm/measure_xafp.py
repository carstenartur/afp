"""Measure full browser index and sequential SVG creation on pinned inputs."""
import os
import sys
import time
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Event, Thread

import psutil
from playwright.sync_api import sync_playwright
from check_large_graphics import sources


def sample(stop, values):
    process=psutil.Process()
    while not stop.is_set():
        total=0
        for child in process.children(recursive=True):
            try:
                total+=child.memory_info().rss
            except psutil.NoSuchProcess:
                pass
        values.append(total)
        stop.wait(.1)


def measure(pw, url, file, count, shared=False, tablet=False, retention=False):
    browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
    page=browser.new_page(**pw.devices['iPad Mini']) if tablet else browser.new_page()
    page.goto(url)
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(file)
    if retention:
        client=page.context.new_cdp_session(page)

        def snapshot(stage,collect=False):
            if collect:
                client.send('HeapProfiler.collectGarbage')
            counters=client.send('Memory.getDOMCounters')
            heap=client.send('Runtime.getHeapUsage')['usedSize']
            print(file.name,stage,counters,'main JS heap bytes',heap,flush=True)

        snapshot('before')
    samples=[]
    stop=Event()
    watcher=Thread(target=sample,args=(stop,samples))
    watcher.start()
    try:
        start=time.perf_counter()
        pages=page.evaluate("""async sharedPhotos=>{
            const {openAfp}=await import('/index.mjs')
            window.doc=await openAfp(document.querySelector('input').files[0],{gocaNormalWidthPt:0.4,sharedPhotos})
            return doc.pageCount
        }""",shared)
        chars=nodes=0
        for n in range(1,pages+1):
            if retention:
                page.evaluate("""async n=>document.querySelector('main').replaceChildren(await doc.page(n))""",n)
                if n==pages or n%30==0:
                    snapshot(n)
                continue
            size,number=page.evaluate("""async ([n,tablet])=>{
                const svg=await doc.page(n)
                document.querySelector('main').replaceChildren(svg)
                let count=1
                if(tablet){
                    const walker=document.createTreeWalker(svg,NodeFilter.SHOW_ALL)
                    while(walker.nextNode())count++
                }
                return [svg.outerHTML.length,count]
            }""",[n,tablet])
            chars+=size
            nodes+=number
        if retention:
            assert pages==count
            snapshot('open after GC',True)
            page.evaluate("document.querySelector('main').replaceChildren();doc.close()")
            snapshot('closed after GC',True)
            return
        page.evaluate('doc.close()')
        elapsed=time.perf_counter()-start
        assert pages==count
        print(file.name,pages,round(elapsed,3),'sec',round(max(samples)/2**20,1),'MiB peak child RSS',chars,'chars',f'{nodes} nodes' if tablet else '',flush=True)
    finally:
        stop.set()
        watcher.join()
        browser.close()


if __name__=='__main__':
    handler=partial(SimpleHTTPRequestHandler,directory=sys.argv[2])
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
        Thread(target=server.serve_forever,daemon=True).start()
        for name,(count,digest) in sources.items():
            file=Path(sys.argv[1])/name
            assert sha256(file.read_bytes()).hexdigest()==digest
            measure(pw,'http://127.0.0.1:%d/'%server.server_port,file,count,
                    '--shared-photos' in sys.argv[3:],'--tablet' in sys.argv[3:],
                    '--retention' in sys.argv[3:])
        server.shutdown()
