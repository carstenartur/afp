"""Opt-in checks against a pinned readAFP checkout and Apache FOP output."""
from base64 import b64decode
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import math
import re
import struct
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread
import xml.etree.ElementTree as ET

from PIL import Image
from playwright.sync_api import sync_playwright
from readafp.parser import parse_file
from readafp.ptoca import extract_pages
from readafp.render import page_to_svg

samples = {
    'goca_sample': 'a8e8019f8657edcace2576a06c56eb264835f23c33bc64fa8385158bcf2726e1',
    'goca_arc_sample': '18177a3299e53fe761ae8b583dee142b4fee48f7cc6833f2cd5078380dcdb460',
    'resource_any_name': '7646e1017f86f8995064c423fcc76211495e2010d6fb79e44d3d1a0cb2d1254e',
    'resource_name_match': 'd4436177781faeb9fd1c86726c49b88d1b3259ccb0c677a86d3db0290717ce64',
    'resource_no_end_name': '224fc4e32e09395a3723c59c5b799a822ef0e6ade4e41cfde868078344fbfaaf',
    'resource_name_mismatch': '8f09413744952b5cb77397eb859bfb41440462369d987bbd00a0ed75224ce356',
}


def field(tag, data=b''):
    return b'Z' + (8+len(data)).to_bytes(2,'big') + bytes.fromhex(tag) + bytes(3) + data


def check(page, files, negative=False, width=0):
    result = subprocess.run(['java',f'-Dafp.gocaWidth={width}','-cp',os.environ['AFP_CP'],'tools/ResourcePreview.java',*files],
                            capture_output=True, text=True, timeout=30)
    page.set_content('<input type=file multiple><main></main>')
    page.locator('input').set_input_files(files)
    browser = page.evaluate("""async width => {
        const [file,...resources]=document.querySelector('input').files
        let handle
        try {
            handle=await (await import('/index.mjs')).openAfp(file,{resources,gocaNormalWidthPt:width})
            if (handle.pageCount!==1) throw Error('Expected one page')
            const svg=await handle.page(1)
            document.querySelector('main').append(svg)
            for (const g of svg.querySelectorAll('[clip-path]'))
                if (!svg.querySelector(g.getAttribute('clip-path').slice(4,-1))) throw Error('Missing clip')
            return svg.outerHTML
        } catch(e) {return String(e)}
        finally {handle?.close()}
    }""",width)
    if negative:
        assert result.returncode and all('Page segment name mismatch' in s for s in (result.stderr,browser))
        return
    assert result.returncode==0, result.stderr
    assert browser.startswith('<svg'), browser
    return result.stdout,browser


def geometry(page, svg):
    return page.evaluate("""xml => {
        const root = document.importNode(new DOMParser().parseFromString(xml,'image/svg+xml').documentElement,true)
        document.querySelector('main').replaceChildren(root)
        root.style.width='612px'
        root.style.height='792px'
        const origin=root.getBoundingClientRect()
        return Array.from(root.querySelectorAll('g > path, svg > path, polyline, ellipse'), node=>{
            const b=node.getBoundingClientRect()
            return [node.getAttribute('stroke'),node.getAttribute('fill'),
                    b.left-origin.left,b.top-origin.top,b.right-origin.left,b.bottom-origin.top]
        })
    }""",svg)


def pixels(svg):
    image, = ET.fromstring(svg).findall('.//{*}image')
    return Image.open(BytesIO(b64decode(image.get('href').split(',')[1]))).convert('L')


def segment_pixels(data):
    chunks = bytearray()
    while data:
        size = int.from_bytes(data[1:3],'big')+1
        assert 9 <= size <= len(data)
        if data[3:6].hex()=='d3eefb':
            chunks.extend(data[9:size])
        data=data[size:]
    # Independently unpack the two uncompressed image data parameters.
    packed=bytearray()
    i=chunks.index(bytes.fromhex('fe92'))
    while chunks[i:i+2]==bytes.fromhex('fe92'):
        n=int.from_bytes(chunks[i+2:i+4],'big')
        packed.extend(chunks[i+4:i+4+n])
        i+=4+n
    assert len(packed)==608*200//8
    return Image.frombytes('1',(608,200),bytes(v^255 for v in packed)).convert('L')


def arc_bounds(data):
    # Independent sampling of the original GSAP matrix and GPARC angles,
    # including the line from the center. No cubic conversion or SVG rounding.
    while data:
        n=int.from_bytes(data[1:3],'big')+1
        assert 9 <= n <= len(data)
        tag,body,data=data[3:6].hex(),data[9:n],data[n:]
        if tag=='d3ac6b':
            left=int.from_bytes(body[2:5],'big')
            top=int.from_bytes(body[5:8],'big')
        if tag=='d3eebb':
            assert body[-20:-18]==b'\xe3\x12' and body[-30:-28]==b'\x22\x08'
            p,q,r,s=struct.unpack('>hhhh',body[-28:-20])
            x,y,cx,cy,m,start,sweep=struct.unpack('>hhhhHII',body[-18:])
            assert (x,y)==(cx,cy) and m==256
            xs,ys=[cx],[cy]
            for i in range(4097):
                angle=math.radians((start+sweep*i/4096)/65536)
                xs.append(cx+p*math.cos(angle)+r*math.sin(angle))
                ys.append(cy+s*math.cos(angle)+q*math.sin(angle))
            yield [(left+min(xs))/20,(top+4320-max(ys))/20,
                   (left+max(xs))/20,(top+4320-min(ys))/20]


def run(page, directory, doc):
    for name,digest in samples.items():
        segment=name.startswith('resource')
        source=(directory/'github-samples/fop' if segment else directory)/(name+'.afp')
        data=source.read_bytes()
        assert sha256(data).hexdigest()==digest
        negative=name.endswith('mismatch')
        result=check(page,[doc,source] if segment else [source],negative)
        if negative:
            print(name,'rejected in both readers')
        elif segment:
            expected=segment_pixels(data)
            for svg in result:
                image=pixels(svg)
                assert image.size==expected.size and image.tobytes()==expected.tobytes()
            print(name,'all 121600 pixels match')
        else:
            java,browser=[geometry(page,svg) for svg in result]
            ref=geometry(page,page_to_svg(extract_pages(parse_file(str(source)))[0]))
            assert java==browser and len(java)==len(ref)==(7 if 'arc' in name else 4)
            assert all(a[0]==b[0] for a,b in zip(java,ref))
            delta=max(abs(x-y) for a,b in zip(java,ref) for x,y in zip(a[2:],b[2:]))
            print(name,'max bound delta',round(delta,4),'pt, fill differences',sum(a[1]!=b[1] for a,b in zip(java,ref)))
            if 'arc' in name:
                source_bounds=list(arc_bounds(data))
                assert len(source_bounds)==len(java)
                error=max(abs(x-y) for a,b in zip(java,source_bounds) for x,y in zip(a[2:],b))
                print('max deviation from sampled arc bounds',round(error,5),'pt')
                assert error<.002
            else:
                assert delta<.25
                assert [a[1] for a in java]==['#2255cc','none','none','none']

    if len(sys.argv)>3:
        from check_external_overlays import fixtures
        for name,digest in fixtures.items():
            source=Path(sys.argv[3])/(name+'.afp')
            data=source.read_bytes()
            assert sha256(data).hexdigest()==digest
            i=0
            while i<len(data):
                tag=data[i+3:i+6].hex()
                i+=int.from_bytes(data[i+1:i+3],'big')+1
                if tag=='d3a9c6':
                    break
            assert data[i+3:i+6].hex()=='d3a8a8'
            resource=doc.with_suffix('.res')
            resource.write_bytes(data[:i])
            doc.write_bytes(data[i:])
            inline_java,inline_web=check(page,[source])
            external_java,external_web=check(page,[doc,resource])
            assert inline_java==external_java
            # Every new handle namespaces its embedded font aliases with a fresh UUID.
            prefix=r'afp[0-9a-f]{32}(?=AFPEmbedded)'
            assert re.sub(prefix,'',inline_web)==re.sub(prefix,'',external_web)
            print(name,'external form, overlay and font group matches inline SVG in both readers')

    for arg in (2,4):
        if len(sys.argv)<=arg:
            continue
        import fitz
        base=Path(sys.argv[arg])
        pair=check(page,[base.with_suffix('.afp')],width=.4)
        java,browser=[geometry(page,svg) for svg in pair]
        assert java==browser and len(java)==3
        with fitz.open(base.with_suffix('.pdf')) as pdf:
            drawings=pdf[0].get_drawings()
        assert len(drawings)==3
        for i,(row,reference) in enumerate(zip(java,drawings)):
            expected='#%02x%02x%02x'%tuple(round(255*c) for c in (reference['fill'] or reference['color']))
            assert expected in row[:2]
            delta=max(abs(x-y) for x,y in zip(row[2:],reference['rect']))
            print(expected,'FOP PDF max bound delta',round(delta,4),'pt')
            assert delta < .5
            if reference['color'] is not None:
                for svg in pair:
                    path=ET.fromstring(svg).find(f'.//{{*}}path[@stroke="{expected}"]')
                    assert math.isclose(float(path.get('stroke-width')),reference['width'],abs_tol=.001)
                    assert path.get('stroke-linecap')==path.get('stroke-linejoin')=='round'
                    if arg==4:
                        # FOP maps arbitrary source patterns to discrete GOCA line types.
                        assert list(map(float,path.get('stroke-dasharray','').split()))==[[],[0,6],[6,6]][i]
                print('matched PDF stroke width',reference['width'],'pt')


if __name__=='__main__':
    handler=partial(SimpleHTTPRequestHandler,directory='target/consumer')
    with TemporaryDirectory() as tmp, ThreadingHTTPServer(('127.0.0.1',0),handler) as server, sync_playwright() as pw:
        doc=Path(tmp)/'include.afp'
        doc.write_bytes(field('d3a8a8')+field('d3a8af')+field('d3a8c9')+
                        field('d3a6af',bytes.fromhex('000009600960000700000900000000'))+
                        field('d3a9c9')+field('d3af5f',bytes.fromhex('e2f1c3d6c4c5d8d90000780000f0'))+
                        field('d3a9af')+field('d3a9a8'))
        Thread(target=server.serve_forever,daemon=True).start()
        browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
        page=browser.new_page()
        page.goto('http://127.0.0.1:%d/'%server.server_port)
        run(page,Path(sys.argv[1]),doc)
        browser.close()
        server.shutdown()
