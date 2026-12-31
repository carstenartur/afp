import {engine} from './fonts.mjs'
let openDocument, renderPage, pageText, pageStart, pageLength, streamRgba, exportRaster, exportPdf

// Set up the message handler before awaiting the asynchronous module load.
async function initialize(runtime) {
  if (runtime!=='js') {
    try {
      const {load}=await import('./preview-runtime.mjs')
      const module=await load(new URL('./preview.wasm',import.meta.url).href)
      return {runtime:'wasm',api:module.exports}
    } catch (error) {
      if (runtime==='wasm') throw error
    }
  }
  return {runtime:'js',api:await import('./preview.mjs')}
}
import directions from './direction.mjs'
import cp500 from './cp500.mjs'

// UAX #9 P2/P3. Ignore characters inside directional isolates.
function rtl(text) {
  let depth = 0
  for (const char of text) {
    const cp = char.codePointAt(0)
    if (cp >= 0x2066 && cp <= 0x2068) { depth++; continue }
    if (cp === 0x2069 && depth) { depth--; continue }
    if (depth) continue
    let low = 0, high = directions.length
    while (high - low > 1) {
      const mid = (low + high) >>> 1
      if ((directions[mid] >>> 2) <= cp) low = mid
      else high = mid
    }
    const strong = directions[low] & 3
    if (strong) return strong === 2
  }
  return false
}

// A conservative preview policy. Never export fonts or accept bitmap-only embedding.
function checkFont(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const type = view.getUint32(0)
  if (type !== 0x10000 && type !== 0x4f54544f) throw new Error('Expected TrueType or OpenType')
  const count = view.getUint16(4)
  let rights
  for (let i = 0; i < count; ++i) {
    const p = 12 + i * 16
    if (view.getUint32(p) !== 0x4f532f32) continue
    const start = view.getUint32(p + 8)
    const length = view.getUint32(p + 12)
    if (length < 10 || start + length > bytes.length || rights !== undefined) throw new Error('Invalid OS/2 table')
    rights = view.getUint16(start + 8)
  }
  if (rights === undefined || ![0, 4, 8].includes(rights & ~0x100))
    throw new Error('Font embedding permissions unavailable or restricted')
}

// Inspect the frame before the browser allocates a decoded bitmap.
function checkFrame(bytes, width, height) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let p = 2
  while (p < bytes.length && bytes[p++] === 255) {
    while (bytes[p] === 255) p++
    const marker = bytes[p++]
    const length = view.getUint16(p)
    if (length < 2 || p + length > bytes.length || marker === 0xda) break
    if ([0xc0, 0xc1, 0xc2].includes(marker)) {
      if (length < 8 || view.getUint16(p + 3) !== height || view.getUint16(p + 5) !== width) break
      return
    }
    p += length
  }
  throw new Error('Unsupported JPEG frame or dimensions')
}

async function jpeg(bytes, width, height, done) {
  let bitmap, canvas, result = null
  try {
    checkFrame(bytes, width, height)
    bitmap = await createImageBitmap(new Blob([bytes], {type:'image/jpeg'}))
    if (bitmap.width !== width || bitmap.height !== height) throw new Error('Unexpected image dimensions')
    canvas = new OffscreenCanvas(width, height)
    const ctx = canvas.getContext('2d')
    ctx.drawImage(bitmap, 0, 0)
    result = new Uint8Array(ctx.getImageData(0, 0, width, height).data.buffer)
  } catch {
    // The Java codec reports the error through the same channel as other IOCA failures.
  } finally {
    bitmap?.close()
    if (canvas) canvas.width = 0
    queueMicrotask(() => done(result))
  }
}

function call(fn, ...args) {
  return new Promise((resolve, reject) => fn(...args,
    (error, value) => error ? reject(new Error(error)) : resolve(value)))
}

let renderer, measured, painted
function retry(words,pixels) {
  return new Promise(resolve=>{
    painted=resolve
    self.postMessage({paint:true,words,pixels},[words.buffer])
  })
}

function vertical(alias,size,text,done) {
  measured = done
  self.postMessage({vertical:true,alias,size,text})
}

// Retain a single window for adjacent pages. Read only the requested range
// after a seek, then read ahead once adjacent requests resume.
function windowedSource(file, reader) {
  const empty = new Uint8Array(0)
  let buffer = empty, base = 0, end = 0
  return (start, length) => {
    if (!length || start >= file.size) return empty
    const limit = Math.min(file.size, start + length)
    if (start < base || limit > base + buffer.length) {
      const sequential = start >= end && start - end <= 1024
      base = start
      const stop = sequential ? Math.max(limit, start + 262144) : limit
      buffer = new Uint8Array(reader.readAsArrayBuffer(file.slice(start, stop)))
    }
    end = limit
    return buffer.subarray(start - base, limit - base)
  }
}

async function open({runtime,file,cmykProfile,resources,axes,palette,variationSettings,sharedPhotos}) {
  const loaded=await initialize(runtime)
  if (cmykProfile) {
    const {createCmykTransform}=await import("./icc.mjs")
    loaded.api.setCmykTransform(await createCmykTransform(cmykProfile))
  }
  ;({openDocument, renderPage, pageText, pageStart, pageLength, streamRgba, exportRaster, exportPdf}=loaded.api)
  renderer = await engine(axes,palette,retry)
  if (!(file instanceof Blob) || file.size > 0x7fffffff) throw new Error('Expected a file smaller than 2 GiB')
  const reader = new FileReaderSync()
  const ctx = new OffscreenCanvas(1, 1).getContext('2d')
  const fonts = []
  const count = Number(await call(openDocument,
    windowedSource(file, reader),
    resources.length,
    (id, start, length) => new Uint8Array(reader.readAsArrayBuffer(resources[id].slice(start, start + length))),
    (alias, bytes) => {
      if (alias?.startsWith('AFPEmbedded')) fonts.push({alias,bytes})
      return renderer.register(alias,bytes)
    },
    (alias, size, text) => {
      ctx.font = size + 'px ' + alias
      return ctx.measureText(text).width
    }, jpeg, rtl, renderer.paint, vertical,
    sharedPhotos ? bytes => self.postMessage({photo:new Blob([bytes],{type:'image/jpeg'})}) : null))
  for (const {alias, bytes} of fonts) {
    checkFont(bytes)
    self.fonts.add(await new FontFace(alias, bytes, {variationSettings}).load())
  }
  self.postMessage({count, fonts, runtime:loaded.runtime})
}

// Use the worker's registered fonts. Transfer only the transformed ink rectangle.
function textTile(width,height) {
  const tile=new OffscreenCanvas(1,1)
  const ctx=tile.getContext('2d',{willReadFrequently:true})
  return (family,text,size,color,a,b,c,d,x,y,done)=>{
    if (!(size>0 && size<=16384) || text.length>1000000) return
    const font=size+'px '+family
    ctx.font=font
    const m=ctx.measureText(text)
    const xs=[-m.actualBoundingBoxLeft,m.actualBoundingBoxRight]
    const ys=[-m.actualBoundingBoxAscent,m.actualBoundingBoxDescent]
    const corners=xs.flatMap(u=>ys.map(v=>[a*u+c*v+x,b*u+d*v+y]))
    const left=Math.max(0,Math.floor(Math.min(...corners.map(p=>p[0])))-2)
    const top=Math.max(0,Math.floor(Math.min(...corners.map(p=>p[1])))-2)
    const w=Math.min(width,Math.ceil(Math.max(...corners.map(p=>p[0])))+2)-left
    const h=Math.min(height,Math.ceil(Math.max(...corners.map(p=>p[1])))+2)-top
    if(w<=0 || h<=0) return done(0,0,0,0,new Uint8Array())
    if(!(w*h<=4000000))return
    tile.width=w
    tile.height=h
    ctx.font=font
    ctx.setTransform(a,b,c,d,x-left,y-top)
    ctx.fillStyle='rgb('+(color>>16&255)+','+(color>>8&255)+','+(color&255)+')'
    ctx.globalAlpha=(color>>>24)/255
    ctx.fillText(text,0,0)
    done(left,top,w,h,new Uint8Array(ctx.getImageData(0,0,w,h).data.buffer))
  }
}

// Read the same bounded windows even when rendering cannot open the file.
// No font, graphics or color management engine is needed for this pass.
async function validate(file) {
  if (!(file instanceof Blob) || file.size > 0x7fffffff) throw new Error('Expected a file smaller than 2 GiB')
  // Chromium 151 can terminate the tab inside the Wasm-GC validator on a
  // malformed page descriptor. Run these Java checks via TeaVM JS so a
  // validation failure remains a report. Rendering keeps its own runtime.
  const {api} = await initialize('js')
  const read = windowedSource(file, new FileReaderSync())
  let next = 0
  const report = await call(api.validateDocument, (start, length) => {
    if (start >= next) {
      self.postMessage({position:start})
      next = start + 4194304
    }
    return read(start, length)
  })
  self.postMessage({report})
}

async function request(data) {
  try {
    if (data.validate) await validate(data.validate)
    else if (data.file) await open(data)
    else if (renderer) {
      if (data.rangeOnly) {
        self.postMessage({id:data.id,range:{start:pageStart(data.number),length:pageLength(data.number)}})
        return
      }
      renderer.reset(data.portable)
      if (data.textOnly) {
        const text = await call(pageText,data.number,cp500,data.partners,data.gocaNormalWidthPt)
        self.postMessage({id:data.id,text})
        return
      }
      if (data.raster) {
        const {width,height,fullHeight=height,top=0}=data.raster
        if(data.raster.format){
          const {format,rows}=data.raster
          const parts=[]
          await call(exportRaster,data.number,cp500,data.partners,data.gocaNormalWidthPt,
            data.wholePointJpegs,width,height,rows,format==='pdf',textTile(width,Math.min(rows,height)),
            bytes=>parts.push(new Blob([bytes])))
          const encoded=new Blob(parts,{type:format==='pdf'?'application/pdf':'image/png'})
          self.postMessage({id:data.id,encoded})
          return
        }
        if (!Number.isInteger(width) || !Number.isInteger(height) || width<1 || height<1 ||
            width*height>4000000) throw new RangeError('Invalid raster dimensions')
        const rgba=new Uint8ClampedArray(width*height*4)
        await call(streamRgba,data.number,cp500,data.partners,data.gocaNormalWidthPt,
          data.wholePointJpegs,width,height,fullHeight,top,textTile(width,height),new Uint32Array(rgba.buffer))
        self.postMessage({id:data.id,rgba},[rgba.buffer])
        return
      }
      if (data.pdf) {
        const {last,font,srgbProfile,bookmarks}=data.pdf
        const parts=[]
        await call(exportPdf,data.number,last,cp500,data.partners,data.gocaNormalWidthPt,
          data.wholePointJpegs,font,srgbProfile,crypto.getRandomValues(new Uint8Array(16)),bookmarks,
          bytes=>parts.push(new Blob([bytes])))
        self.postMessage({id:data.id,pdf:new Blob(parts,{type:'application/pdf'})})
        return
      }
      self.postMessage({id: data.id, svg: await call(renderPage, data.number, cp500, data.partners, data.gocaNormalWidthPt, data.print, data.wholePointJpegs, data.trace===true)})
    } else throw new Error('Missing font engine')
  } catch (error) {
    self.postMessage({id: data.id, error: renderer?.failure || error.message || 'Invalid AFP document'})
  }
}

// A JPEG can suspend a TeaVM call. Process subsequent requests after it resumes.
let queue = Promise.resolve()
self.onmessage = ({data}) => {
  if (data.paint) {
    const callback=painted
    painted=null
    callback(data.bytes)
  } else if (data.vertical) {
    const callback = measured
    measured = null
    callback(data.width)
  } else queue = queue.then(() => request(data))
}
