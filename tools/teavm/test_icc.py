"""Compare packed browser conversion and optional raw BIM streams with IccReference."""
import base64
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import os
from pathlib import Path
import sys
from threading import Thread
from playwright.sync_api import sync_playwright


def field(code, data=b''):
    return b'\x5a' + (8 + len(data)).to_bytes(2, 'big') + bytes.fromhex(code) + bytes(3) + data


def wrap(image):
    descriptor = field('d3a6af', bytes.fromhex('000009600960000700000900000000'))
    return (field('d3a8a8') + field('d3a8af') + field('d3a8c9') + descriptor +
            field('d3a9c9') + image + field('d3a9af') + field('d3a9a8'))


def encode(data):
    return base64.b64encode(data).decode()


profile, root, *images = map(Path, sys.argv[1:])
with ThreadingHTTPServer(('127.0.0.1', 0), partial(SimpleHTTPRequestHandler, directory='target/consumer')) as server:
    Thread(target=server.serve_forever, daemon=True).start()
    with sync_playwright() as pw:
        cases = [('grid', (root/'grid.cmyk').read_bytes(), None)]
        for i, image in enumerate(images):
            for runtime in ['wasm', 'js']:
                cases.append((f'image{i}', wrap(image.read_bytes()), runtime))
        for name, data, runtime in cases:
            browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
            page = browser.new_page()
            page.goto(f'http://127.0.0.1:{server.server_port}/')
            page.evaluate("""async ([encoded,runtime]) => {
              window.unpack = s => Uint8Array.fromBase64(s)
              window.profile = new Blob([unpack(encoded)])
              window.openAfp = (await import('./index.mjs')).openAfp
              if (!runtime) window.transform = await (await import('./icc.mjs')).createCmykTransform(profile)
            }""", [encode(profile.read_bytes()),runtime])
            result = page.evaluate("""async ([src, ref, runtime]) => {
              const input = unpack(src), expected = unpack(ref)
              let actual
              if (!runtime) {
                actual = new Uint8Array(input.length / 4 * 3)
                for (let i=0; i<input.length; i+=65536)
                  actual.set(transform(input.subarray(i, i+65536)), i / 4 * 3)
              } else {
                const doc = await openAfp(new Blob([input]), {runtime, cmykProfile:profile})
                try {
                  const href = (await doc.page(1)).querySelector('image').href.baseVal
                  const bitmap = await createImageBitmap(new Blob([unpack(href.split(',')[1])],{type:'image/png'}))
                  const {width, height} = bitmap
                  const ctx = new OffscreenCanvas(width,height).getContext('2d')
                  ctx.drawImage(bitmap, 0, 0)
                  const rgba = ctx.getImageData(0,0,width,height).data
                  if (rgba.some((v,i)=>i%4===3 && v!==255)) throw Error('Unexpected alpha')
                  actual = new Uint8Array(width*height*3)
                  for (let i=0,j=0; i<rgba.length; i++) if (i%4!==3) actual[j++]=rgba[i]
                } finally { doc.close() }
              }
              if (actual.length !== expected.length) throw Error('Size mismatch')
              let sum=0, max=0
              for (let i=0; i<actual.length; i++) {
                const diff = Math.abs(actual[i]-expected[i])
                sum += diff
                max = Math.max(max,diff)
              }
              return {pixels:actual.length/3, mean:sum/actual.length, max}
            }""", [encode(data), encode((root/(name+".rgb")).read_bytes()), runtime])
            print(name, runtime, result, flush=True)
            assert result["mean"] < 0.1 and result["max"] <= 3, result
            page.close()
            browser.close()
