"""Offline large AFP checks. Inputs and comparison scope in docs/external-afp-corpus.md."""
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
from tempfile import TemporaryDirectory
from threading import Thread

import fitz
import numpy as np
from PIL import Image
from playwright.sync_api import sync_playwright

sources = {
    'fillet.AFP': (5, '72a9580dd635d50c9655e590d7cc5c54b8f87dfab0e276e6129994fbf1370069'),
    '_provini.afp': (136, '3a364277d92d1bd164510a8dadbc402b674a88f13b965e06f1bdfcdd79b610e9'),
    '_provini (1).afp': (152, '1601a0c9ffc537818f8c34dce5e7e145b8f48a1923197add213ec617b329ac52'),
}
references = {
    1: '31028c85da70caf1b1ff56de58b14c1c42366362f187dd59ac80cb69637722b3',
    2: 'ee743a2ba6d2ad0fc303a696b91d39056aff90376256e7ba7366e6ae9e3291a5',
    4: 'f8bb8a946de9949d3e7657f9d555ed394ab40da3c1451184ae99c1705fb02c4d',
}


def java(tool, *files, options=()):
    return subprocess.check_output(['java',*options,'-Dafp.gocaWidth=0.4','-cp',os.environ['AFP_CP'],
                                    'tools/'+tool+'.java',*files],text=True,timeout=90)


def fields(data):
    i=0
    while i<len(data):
        size=1+int.from_bytes(data[i+1:i+3],'big')
        assert data[i]==90 and 9<=size<=len(data)-i
        yield data[i+3:i+6].hex(),data[i:i+size]
        i+=size


def isolate(directory, target):
    results=java('FieldCheck',*(directory/name for name in sources)).splitlines()
    assert len(results)==len(sources)
    for (name,(pages,digest)),result in zip(sources.items(),results):
        data=(directory/name).read_bytes()
        assert sha256(data).hexdigest()==digest
        assert result.split()==[digest,str(pages),str(sum(1 for _ in fields(data))),
                                '8' if name=='fillet.AFP' else '0']
        print(name,'raw field round trip',result)
    # Preserve page boundaries, PGDs and every byte between BGR and EGR.
    out=bytearray()
    inside=False
    for tag,raw in fields((directory/'fillet.AFP').read_bytes()):
        if tag=='d3a8bb':
            inside=True
        if inside or tag in ('d3a8a8','d3a8af','d3a8c9','d3a6af','d3a9c9','d3a9af','d3a9a8'):
            out.extend(raw)
        if tag=='d3a9bb':
            inside=False
    target.write_bytes(out)


def transformed(page, target):
    # Synthetic mapping controls. An independent expectation in points for
    # a 30 x 30 window, 120 x 60 object area and rotated origin (150,90).
    def sf(tag, body=''):
        data=bytes.fromhex(body)
        return b'Z'+(len(data)+8).to_bytes(2,'big')+bytes.fromhex('d3'+tag)+bytes(3)+data

    pre=sf('a8a8')+sf('a8af')+sf('a8c9')+sf('a6af','0000096009600007f8000a50000000')+sf('a9c9')
    orders='0a026880c00e2000000000000064006400140028600029078200d10a000000640000000800019201aa9300'
    orders+='28096880c00a2000000000000064006460003800340400000001c306000a0014c1c2'
    colors='0d00010000000008080800ff00000000ff0101138800ff00'
    area='080128016880c00a200000000000006400646000'
    orders+='fedc0024000001010000000000640000'+colors+area+'df03000001'
    orders+='22080032001900000000fedd002800000101003200320000003200320100'+colors+area
    gad='700c000000000000%04x00000000'%(len(orders)//2)+orders
    for mode,expected in [('10',[1,1,5,7]),('20',[2,2,30,0]),('30',[1,1,45,15]),('60',[4,2,0,0])]:
        data=pre+sf('a8bb')+sf('a8c7')+sf('a66b','034301084b000002d002d0094c0200007800003c')
        data+=sf('ac6b','01170001f400012c2d005a000000000500000700002d0001')
        data+=sf('abbb','00050304'+mode)+sf('a6bb','f612400000000960096000000000006400000064')
        target.write_bytes(data+sf('a9c7')+sf('eebb',gad)+sf('a9bb')+sf('a9af')+sf('a9a8'))
        page.set_content('<input type=file>')
        page.locator('input').set_input_files(target)
        web=page.evaluate("""async ()=>{
            const {openAfp}=await import('/index.mjs')
            const doc=await openAfp(document.querySelector('input').files[0])
            try {
                const first=await doc.page(1), other=await doc.page(1)
                const ids=new Set(Array.from(first.querySelectorAll('[id]'), n=>n.id))
                if ([...other.querySelectorAll('[id]')].some(n=>ids.has(n.id))) throw Error('duplicate SVG id')
                return first.outerHTML
            } finally { doc.close() }
        }""")
        sx,sy,dx,dy=expected
        for xml in (java('ResourcePreview',target),web):
            root=ET.fromstring(xml)
            groups=root.findall('.//{*}g[@transform]')
            assert len(groups)==8
            pattern=root.find('.//{*}pattern')
            assert groups[3][-1].get('fill')=='url(#'+pattern.get('id')+')'
            assert [g[0].text for g in groups[4:6]]==['A','B']
            for group,name in zip(groups[6:],('linearGradient','radialGradient')):
                gradient=group.find('.//{*}'+name)
                assert group[-1].get('fill')=='url(#'+gradient.get('id')+')'
                assert [s.get('stop-color') for s in gradient]==['#ff0000','#00ff00','#0000ff']
            for group in groups[:4]:
                assert list(map(float,group.get('transform')[7:-1].split()))==[0,sx,-sy,0,150-dy,90+dx]
            assert groups[0][0].get('d').count('C')==4 and groups[1][0].get('fill')=='#ff0000'
            assert abs(float(groups[2][0].get('width'))*sx-2.4)<1e-6
            assert abs(float(groups[2][0].get('height'))*sy-.3)<1e-6
    print('Four rotated mappings, rounded boxes, markers and unscaled image pels passed')


def check_quadrants(source, xml, n):
    # The long wave on these pages has 7 GFLT points. Recover each ellipse
    # directly from the AFP tangents and test the implicit unit-circle equation.
    page=0
    for tag,raw in fields(source.read_bytes()):
        if tag=='d3a8af':
            page+=1
        if tag=='d3eebb' and page==n and b'\xc5\x1c' in raw:
            start=raw.index(b'\xc5\x1c')+2
            break
    else:
        raise AssertionError('missing wave')
    points=np.frombuffer(raw[start:start+28],dtype='>i2').reshape(-1,2).astype(float)
    points[:,1]=3000-points[:,1]
    points*=.24
    color='#fa0000' if n==1 else '#0055a6'
    path=ET.fromstring(xml).find(f'.//{{*}}path[@fill="{color}"]').get('d').split()
    assert path.pop(0)=='M'
    first=np.array([float(path.pop(0)),float(path.pop(0))])
    t=np.linspace(0,1,257)[:,None]
    worst=0
    for i in range(1,len(points)-1):
        a=points[0] if i==1 else (points[i-1]+points[i])/2
        b=points[i]
        c=points[-1] if i==len(points)-2 else (b+points[i+1])/2
        center=a+c-b
        axes=np.column_stack([a-center,c-center])
        assert np.allclose(first,a)
        for _ in range(2):
            assert path.pop(0)=='C'
            p,q,r=np.array([float(path.pop(0)) for _ in range(6)]).reshape(3,2)
            cubic=(1-t)**3*first+3*(1-t)**2*t*p+3*(1-t)*t**2*q+t**3*r
            if np.linalg.matrix_rank(axes)==1:
                # The middle three points on pages 2 and 4 are exactly collinear.
                projection=((cubic-a)@(c-a))/np.dot(c-a,c-a)
                assert projection.min()>-1e-8 and projection.max()<1+1e-8
                assert np.max(np.abs(cubic-a-projection[:,None]*(c-a)))<1e-6
                first=r
                continue
            uv=(cubic-center)@np.linalg.inv(axes).T
            assert uv.min()>-1e-6
            ellipse=center+(uv/np.linalg.norm(uv,axis=1)[:,None])@axes.T
            worst=max(worst,np.linalg.norm(cubic-ellipse,axis=1).max())
            first=r
        assert np.allclose(first,c)
    print('fillet page',n,'max sampled ellipse error',round(worst,6),'pt')
    assert worst<.002


def mask(image, number):
    rgb=np.asarray(image.convert('RGB')).astype('int16')
    color=[250,0,0] if number==1 else [0,85,166]
    return np.max(np.abs(rgb-color),axis=2)<42


def compare(page, source, directory, pdf=None, dense=False, expected=256):
    # Allow for cumulative segment counts on the generated FOP workload only.
    options=['-Dafp.test.maxSegments='+str(max(1_000_000,expected*128))] if pdf else []
    outputs=java('ResourcePreview',source,options=options).strip().split('</svg>')
    assert outputs.pop()==''
    count=len(outputs)
    assert count==(len(pdf) if pdf else 5)
    page.set_content('<input type=file><main></main>')
    page.locator('input').set_input_files(source)
    assert page.evaluate("""async () => {
        const {openAfp}=await import('/index.mjs')
        window.doc=await openAfp(document.querySelector('input').files[0],{gocaNormalWidthPt:0.4})
        return doc.pageCount
    }""")==count
    total=0
    worst=0
    vertex_error=0
    for index,xml in enumerate(outputs):
        rows=page.evaluate("""async ([num,xml])=>{
            const main=document.querySelector('main')
            const inspect=root=>{
                main.replaceChildren(root)
                root.style.width='612px'
                root.style.height='792px'
                const origin=root.getBoundingClientRect()
                return Array.from(root.querySelectorAll('g > path'),p=>{
                    const b=p.getBoundingClientRect()
                    const vertices=[]
                    if (p.getAttribute('stroke')==='#8844cc') {
                        const m=p.getCTM()
                        const parts=p.getAttribute('d').trim().split(/ +/)
                        for (let k=0;k<parts.length;k+=3) {
                            const pt=new DOMPoint(+parts[k+1],+parts[k+2]).matrixTransform(m)
                            vertices.push([pt.x,pt.y])
                        }
                    }
                    return [p.getAttribute('stroke'),p.getAttribute('fill'),+p.getAttribute('stroke-width'),
                            b.left-origin.left,b.top-origin.top,b.right-origin.left,b.bottom-origin.top,vertices]
                })
            }
            const a=inspect(document.importNode(new DOMParser().parseFromString(xml,'image/svg+xml').documentElement,true))
            const svg=await doc.page(num)
            const b=inspect(svg)
            svg.style.width='816px'
            svg.style.height='1056px'
            return [a,b]
        }""",[index+1,xml+'</svg>'])
        assert rows[0]==rows[1],(index,rows)
        total+=len(rows[0])
        if pdf:
            drawings=pdf[index].get_drawings()
            assert len(drawings)==len(rows[0])==(8 if dense else 6)
            for row,draw in zip(rows[0],drawings):
                assert row[0]=='#%02x%02x%02x'%tuple(round(255*c) for c in draw['color'])
                if row[0]=='#8844cc':
                    assert dense and abs(row[2]-1)<.001 and abs(draw['width']-1)<.003
                    points=[draw['items'][0][1]]+[item[2] for item in draw['items']]
                    assert len(points)==len(row[-1])==300
                    vertex_error=max(vertex_error,np.max(np.abs(np.array(row[-1])-np.array(points))))
                else:
                    assert abs(row[2]-draw['width'])<.001
                worst=max(worst,max(abs(x-y) for x,y in zip(row[3:],draw['rect'])))
        elif index+1 in references:
            n=index+1
            ref=(directory/f'fillet/baseline/fillet-{n}.jpg').read_bytes()
            assert sha256(ref).hexdigest()==references[n]
            a=mask(Image.open(BytesIO(page.locator('main > svg').screenshot())),n)
            b=mask(Image.open(BytesIO(ref)),n)
            overlap=(a&b).sum()/(a|b).sum()
            print('fillet page',n,'color mask IoU',round(overlap,5),a.sum(),b.sum())
            # Full reference pages include unrelated text and images. This score
            # is diagnostic only. Test the actual geometry separately.
            assert a.any() and b.any() and (a&b).any()
            check_quadrants(source,xml+'</svg>',n)
    page.evaluate('doc.close()')
    if pdf:
        if dense:
            print('153600 vertices, maximum coordinate difference',vertex_error,'pt')
            assert vertex_error<.5
        assert count==expected and total==count*(8 if dense else 6) and worst<.5,(count,total,worst)
    else:
        assert total==8
    print(source.name,count,'pages',total,'paths, Java and Chromium agree',
          f'max PDF edge delta {worst:.4f} pt' if pdf else 'isolated graphics only')


if __name__=='__main__':
    import argparse
    parser=argparse.ArgumentParser()
    parser.add_argument("--pages",type=int,default=256)
    parser.add_argument("paths",type=Path,nargs="+")
    args=parser.parse_args()
    directory,base,*extra=args.paths
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with TemporaryDirectory() as tmp, ThreadingHTTPServer(('127.0.0.1',0),handler) as server, sync_playwright() as pw:
        source=Path(tmp)/'graphics.afp'
        isolate(directory,source)
        Thread(target=server.serve_forever,daemon=True).start()
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        page=browser.new_page(viewport={'width':1050,'height':1200})
        page.goto('http://127.0.0.1:%d/'%server.server_port)
        with fitz.open(base.with_suffix('.pdf')) as pdf:
            compare(page,base.with_suffix('.afp'),directory,pdf,expected=args.pages)
        for more in extra:
            with fitz.open(more.with_suffix('.pdf')) as pdf:
                compare(page,more.with_suffix('.afp'),directory,pdf,True)
        compare(page,source,directory)
        transformed(page,Path(tmp)/'rotated.afp')
        browser.close()
        server.shutdown()
