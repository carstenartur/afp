"""Measure indexed access on the non-dense large_goca.py workload with an emulated tablet viewport."""
import argparse
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import random
from statistics import median
from threading import Event, Thread
from time import perf_counter

from playwright.sync_api import sync_playwright
from measure_xafp import sample


def check(page, source, count, check_reads):
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(source)
    before=perf_counter()
    pages=page.evaluate("""async ()=>{
        const {openAfp}=await import('/index.mjs')
        window.doc=await openAfp(document.querySelector('input').files[0],{gocaNormalWidthPt:0.4})
        window.show=async n=>{
            const svg=await doc.page(n)
            document.querySelector('main').replaceChildren(svg)
            const paths=svg.querySelectorAll('g > path')
            const i=Math.floor((n-1)/2)
            const color=j=>'#'+[1+i%255,80+2*((n-1)%2)+j,180+Math.floor(i/255)%76]
                .map(c=>c.toString(16).padStart(2,'0')).join('')
            if(paths.length!==6 || paths[0].getAttribute('stroke')!==color(0) ||
               paths[3].getAttribute('stroke')!==color(1)) throw new Error('Wrong page '+n)
        }
        return doc.pageCount
    }""")
    assert pages==count
    print(count,'pages indexed in',round(perf_counter()-before,3),'s',flush=True)
    worker,=page.workers
    worker.evaluate("""()=>{
        const read=FileReaderSync.prototype.readAsArrayBuffer
        self.stats=[0,0]
        FileReaderSync.prototype.readAsArrayBuffer=function(blob){
            stats[0]++
            stats[1]+=blob.size
            return read.call(this,blob)
        }
    }""")
    timings=[]
    for n in [count,1,count//2,2,count-1]+random.Random(42).sample(range(1,count+1),95):
        timings.append(page.evaluate('async n=>{const t=performance.now();await show(n);return performance.now()-t}',n))
    seeks=worker.evaluate('stats')
    print('100 seeks median',round(median(timings),2),'ms p95',round(sorted(timings)[94],2),
          'ms reads/bytes',seeks,flush=True)
    worker.evaluate('stats=[0,0]')
    start=perf_counter()
    for first in range(1,count+1,64):
        page.evaluate('async ([a,b])=>{for(let n=a;n<=b;n++)await show(n)}',[first,min(count,first+63)])
    scan=worker.evaluate('stats')
    print('all pages',round(perf_counter()-start,3),'s reads/bytes',scan,flush=True)
    page.evaluate('doc.close()')
    if check_reads:
        assert seeks[0]<=100,seeks
        assert scan[0]<=2+source.stat().st_size//250000,scan
        assert scan[1]<=source.stat().st_size+262144,scan


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('consumer',type=Path)
    parser.add_argument('source',type=Path)
    parser.add_argument('pages',type=int)
    parser.add_argument('--check-reads',action='store_true',help='enforce window read bounds on the new build')
    args=parser.parse_args()
    if args.pages<100 or args.pages%2:
        parser.error('expected an even page count of at least 100')
    handler=partial(SimpleHTTPRequestHandler,directory=args.consumer)
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server,sync_playwright() as pw:
        Thread(target=server.serve_forever,daemon=True).start()
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        page=browser.new_page(**pw.devices['iPad Mini'])
        page.goto('http://127.0.0.1:%d/'%server.server_port)
        samples=[]
        stop=Event()
        watcher=Thread(target=sample,args=(stop,samples))
        watcher.start()
        try:
            check(page,args.source,args.pages,args.check_reads)
        finally:
            stop.set()
            watcher.join()
            browser.close()
            server.shutdown()
        print('peak child RSS',round(max(samples)/2**20,1),'MiB')
