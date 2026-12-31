export {openPpml} from './ppml.mjs'
import {compose} from './colr.mjs'
import {vectorImage} from './vector.mjs'

// Some engines parse conic-gradient but suppress foreignObject in SVG images.
// Probe an actual isolated image once per realm, without reading document data.
let portableMode
async function probe() {
  try {
    const img = new Image()
    img.src = 'data:image/svg+xml;base64,'+btoa(
      '<svg xmlns="http://www.w3.org/2000/svg" width="8" height="8">'+
      '<foreignObject width="8" height="8"><div xmlns="http://www.w3.org/1999/xhtml" '+
      'style="width:100%;height:100%;background:conic-gradient(in srgb,red,red)"/></foreignObject>'+
      '<rect width="8" height="8" fill="blue" style="mix-blend-mode:plus-lighter"/></svg>')
    await img.decode()
    const ctx = document.createElement('canvas').getContext('2d')
    ctx.drawImage(img,0,0)
    const [r,g,b,a] = ctx.getImageData(2,2,1,1).data
    if (r!==255 || g || b!==255 || a!==255) return true
    // Nested SVG masks can accumulate significant alpha errors even when
    // the blend keyword works. Keep independent gradients vector in that case.
    const clip=(width,paint)=>v=>v.clip(['M',0,0,'L',width,0,'L',width,50,'L',0,50,'Z'],paint)
    let layer=clip(29,v=>v.solid(0xffff0000))
    const source=clip(14,v=>v.solid(0x800000ff))
    for (let i=0;i<6;i++) {
      const back=layer
      layer=v=>v.composite('xor',back,source)
    }
    const bytes=vectorImage(layer,0,0,29,51)
    img.src='data:image/svg+xml;base64,'+btoa(new TextDecoder().decode(bytes.subarray(10)))
    await img.decode()
    ctx.clearRect(0,0,29,51)
    ctx.drawImage(img,0,0)
    return Math.abs(ctx.getImageData(5,25,1,1).data[3]-128)>4 ? 'composites' : false
  } catch { return true }
}

async function rasterFromSvg(svg,width,height) {
  svg.setAttribute('width',String(width))
  svg.setAttribute('height',String(height))
  svg.setAttribute('preserveAspectRatio','none')
  const url=URL.createObjectURL(new Blob([serializePrint(svg)],{type:'image/svg+xml'}))
  try {
    const image=new Image()
    image.src=url
    await image.decode()
    const canvas=document.createElement('canvas')
    canvas.width=width
    canvas.height=height
    const ctx=canvas.getContext('2d')
    ctx.fillStyle='white'
    ctx.fillRect(0,0,width,height)
    ctx.drawImage(image,0,0,width,height)
    return ctx.getImageData(0,0,width,height)
  } finally { URL.revokeObjectURL(url) }
}

function serializePrint(svg) {
  for (const text of svg.querySelectorAll('text')) {
    if (text.getAttribute('font-family')?.includes('AFPEmbedded'))
      throw new Error('Print SVG requires outlines for embedded text')
  }
  for (const use of svg.querySelectorAll('use')) {
    use.setAttributeNS('http://www.w3.org/1999/xlink','xlink:href',use.getAttribute('href'))
    use.removeAttribute('href')
  }
  for (const image of svg.querySelectorAll('image')) {
    const href = image.getAttribute('href')
    if (!href.startsWith('data:image/png;base64,') && !href.startsWith('data:image/jpeg;base64,')) throw new Error('Unexpected print image')
    image.setAttributeNS('http://www.w3.org/1999/xlink','xlink:href',href)
    image.removeAttribute('href')
  }
  return new XMLSerializer().serializeToString(svg)
}

// Expose only generated SVG primitives. No source XML, CSS or document-provided URLs.
function upright(node) {
  node.style.writingMode = 'vertical-rl'
  node.style.textOrientation = 'upright'
  node.style.fontFeatureSettings = '"vert" 1'
}

function pageElement(svg, prefix, variationSettings, palette, photos) {
  const root = new DOMParser().parseFromString(svg, 'image/svg+xml').documentElement
  if (root.localName !== 'svg') throw new Error('Invalid preview output')
  const clipPrefix = 'p' + crypto.randomUUID().replaceAll('-', '')
  const references = new Map()
  for (const node of root.querySelectorAll('*')) {
    if (!['line', 'text', 'image', 'g', 'path', 'use', 'defs', 'clipPath', 'pattern', 'linearGradient', 'radialGradient', 'stop'].includes(node.localName)) throw new Error('Unexpected page element')
    if (node.localName === 'path' && node.id) {
      if (!/^glyph[0-9]+$/.test(node.id)) throw new Error('Invalid outline identifier')
      references.set('#' + node.id, '#' + clipPrefix + node.id)
      node.id = clipPrefix + node.id
    }
    if (node.localName === 'use') {
      const href = node.getAttribute('href')
      const target = references.get(href)
      if (!target || node.hasAttributeNS('http://www.w3.org/1999/xlink','href')) throw new Error('Invalid outline reference')
      node.setAttribute('href', target)
    }
    if (['pattern', 'linearGradient', 'radialGradient'].includes(node.localName)) {
      if (!/^tile[0-9]+$/.test(node.id)) throw new Error('Invalid pattern identifier')
      node.id = clipPrefix + node.id
    }
    if (node.getAttribute('fill')?.startsWith('url(')) {
      const match = /^url\(#(tile[0-9]+)\)$/.exec(node.getAttribute('fill'))
      if (!match) throw new Error('Invalid pattern reference')
      node.setAttribute('fill', 'url(#' + clipPrefix + match[1] + ')')
    }
    if (node.localName === 'clipPath') {
      if (!/^clip[0-9]+$/.test(node.id)) throw new Error('Invalid clip identifier')
      node.id = clipPrefix + node.id
    }
    if (node.hasAttribute('clip-path')) {
      const match = /^url\(#(clip[0-9]+)\)$/.exec(node.getAttribute('clip-path'))
      if (!match) throw new Error('Invalid clip reference')
      node.setAttribute('clip-path', 'url(#' + clipPrefix + match[1] + ')')
    }
    if (node.localName === 'image') {
      const slot=node.getAttribute('data-afp-photo')
      if (slot!==null) {
        if (!/^(0|[1-9][0-9]{0,2})$/.test(slot) || !photos[Number(slot)] ||
            node.hasAttribute('href') || node.hasAttributeNS('http://www.w3.org/1999/xlink','href'))
          throw new Error('Invalid shared photo')
        node.setAttribute('href',photos[Number(slot)].src)
        node.removeAttribute('data-afp-photo')
      } else if (!/^data:image\/(?:png|jpeg|svg\+xml);base64,/.test(node.getAttribute('href')))
        throw new Error('Expected isolated image')
    }
    let family = node.getAttribute('font-family')
    if (node.localName === 'text') {
      node.style.whiteSpace = 'pre'
      if (family?.startsWith('Vertical')) {
        upright(node)
        family = family.slice(8)
        node.setAttribute('font-family', family)
      }
      node.style.fontVariationSettings = variationSettings
      if (palette) node.style.fontPalette = '--' + prefix
    }
    if (family?.startsWith('AFPEmbedded')) node.setAttribute('font-family', family.split(',').map(name => prefix + name).join(','))
  }
  return document.adoptNode(root)
}

/** Index a Blob without uploading it. Keep the handle alive while displaying its pages. */
export function openAfp(file, {runtime="auto",signal, cmykProfile, resources = [], gocaNormalWidthPt = 0, variations = {}, palette = 0, mixedFonts = [], sharedPhotos = false, wholePointJpegs = false} = {}) {
  if (!['auto','js','wasm'].includes(runtime)) return Promise.reject(new TypeError('Invalid AFP runtime'))
  if (typeof wholePointJpegs !== 'boolean') return Promise.reject(new TypeError('Expected boolean wholePointJpegs'))
  if (cmykProfile !== undefined && (!(cmykProfile instanceof Blob) || cmykProfile.size < 132 || cmykProfile.size > 16777216))
    return Promise.reject(new TypeError("Expected a CMYK ICC profile of 132 bytes to 16 MiB"))
  if (!Array.isArray(resources) || resources.length > 64 || resources.some(r => !(r instanceof Blob))
      || resources.reduce((size,r) => size + r.size, 0) > 32000000)
    return Promise.reject(new TypeError('Expected at most 64 local AFP resource files totaling 32 MB'))
  if (!Number.isFinite(gocaNormalWidthPt) || gocaNormalWidthPt < 0 ||
      (gocaNormalWidthPt > 0 && gocaNormalWidthPt < 0.05) || gocaNormalWidthPt > 3276.75)
    return Promise.reject(new TypeError('Invalid GOCA normal width'))
  const partners = new Uint8Array(256)
  const valid = id => Number.isInteger(id) && id>0 && id<=253
  if (!Array.isArray(mixedFonts) || mixedFonts.length>253) return Promise.reject(new TypeError('Invalid mixed fonts'))
  for (const pair of mixedFonts) {
    if (!valid(pair?.singleByte) || !valid(pair?.doubleByte) || pair.singleByte===pair.doubleByte || partners[pair.singleByte])
      return Promise.reject(new TypeError('Expected distinct FOCA local identifiers'))
    partners[pair.singleByte] = pair.doubleByte
  }
  const axes = Object.entries(variations)
  if (axes.length>64 || axes.some(([tag,value]) => !/^[a-zA-Z0-9 ]{4}$/.test(tag)
      || !Number.isFinite(value) || value < -32768 || value >= 32768))
    return Promise.reject(new TypeError('Invalid variation axes'))
  if (!Number.isInteger(palette) || palette<0 || palette>65535)
    return Promise.reject(new TypeError('Invalid palette index'))
  const variationSettings = axes.map(([tag,value]) => '"' + tag + '" ' + value).join(',') || 'normal'
  return new Promise((resolve, reject) => {
    const worker = new Worker(new URL('./worker.mjs', import.meta.url), {type:'module'})
    const prefix = 'afp' + crypto.randomUUID().replaceAll('-', '')
    const faces = []
    const photos = []
    let photoBytes=0
    let style
    const pending = new Map()
    let serial = 0, closed = false
    // A worker can produce pages faster than the main thread builds the DOM.
    // Send only one page request at a time, keeping queued work as small descriptors.
    function dispatch() {
      if (closed || !pending.size) return
      const {message}=pending.values().next().value
      try { worker.postMessage(message) }
      catch (error) { close(error) }
    }
    function close(error = new DOMException('Preview closed', 'AbortError')) {
      if (closed) return
      closed = true
      signal?.removeEventListener('abort', abort)
      worker.terminate()
      for (const photo of photos) {
        URL.revokeObjectURL(photo.src)
        photo.removeAttribute('src')
      }
      photos.length=0
      style?.remove()
      for (const face of faces) document.fonts.delete(face)
      for (const request of pending.values()) request.reject(error)
      pending.clear()
      reject(error)
    }
    const abort = () => close()
    if (signal?.aborted) return abort()
    signal?.addEventListener('abort', abort, {once:true})
    worker.onerror = () => close(new Error('Cannot run AFP worker'))
    worker.onmessage = async ({data}) => {
      if (closed) return
      if (data.photo) {
        if (!sharedPhotos || !(data.photo instanceof Blob) || data.photo.type!=='image/jpeg' ||
            photos.length>=256 || (photoBytes+=data.photo.size)>8000000)
          return close(new Error('Invalid photo registration'))
        try {
          // Keep the decoded resource available across page replacements.
          const image=new Image()
          image.src=URL.createObjectURL(data.photo)
          photos.push(image)
        } catch (error) { close(error) }
        return
      }
      if (data.paint) {
        try {
          const bytes=compose(data.words,data.pixels,()=>{},true)
          worker.postMessage({paint:true,bytes},[bytes.buffer])
        } catch { worker.postMessage({paint:true,bytes:null}) }
        return
      }
      if (data.vertical) {
        const svg = document.createElementNS('http://www.w3.org/2000/svg','svg')
        const run = document.createElementNS(svg.namespaceURI,'text')
        try {
          svg.style.cssText = 'position:fixed;visibility:hidden;pointer-events:none'
          run.setAttribute('font-family', data.alias.split(',').map(name => prefix+name).join(','))
          run.setAttribute('font-size', data.size)
          run.style.fontVariationSettings = variationSettings
          run.style.whiteSpace = 'pre'
          upright(run)
          run.textContent = data.text
          svg.append(run)
          document.documentElement.append(svg)
          worker.postMessage({vertical:true,width:run.getComputedTextLength()})
        } catch (error) { close(error) }
        finally { svg.remove() }
        return
      }
      if (data.id) {
        const request = pending.get(data.id)
        if (!request) return close(new Error('Unexpected page response'))
        try {
          if (data.error) throw new Error(data.error)
          if (request.message.rangeOnly) request.resolve(data.range)
          else if (request.message.textOnly) request.resolve(data.text)
          else if (data.encoded) request.resolve(data.encoded)
          else if (request.message.raster) {
            const {width,height}=request.message.raster
            request.resolve(new ImageData(data.rgba,width,height))
          } else if (request.message.pdf) request.resolve(data.pdf)
          else request.resolve(pageElement(data.svg, prefix, variationSettings, palette, photos))
        } catch (error) { request.reject(error) }
        pending.delete(data.id)
        dispatch()
        return
      }
      try {
        if (data.error) throw new Error(data.error)
        for (const {alias, bytes} of data.fonts) {
          const face = await new FontFace(prefix + alias, bytes, {variationSettings}).load()
          if (closed) return
          faces.push(face)
          document.fonts.add(face)
        }
        if (palette && faces.length) {
          style = document.createElement('style')
          style.textContent = '@font-palette-values --' + prefix + '{font-family:' +
            faces.map(face => face.family).join(',') + ';base-palette:' + palette + '}'
          document.head.append(style)
        }
        function render(number, portable, print=false, pdf=null, raster=null, options={}) {
          if (closed) return Promise.reject(new Error('Preview closed'))
          if (!Number.isInteger(number) || number < 1 || number > data.count)
            return Promise.reject(new RangeError('Page out of range'))
          return new Promise((resolvePage, rejectPage) => {
            const id = ++serial
            const message={id, number, pdf, raster, ...options, partners, portable, print, gocaNormalWidthPt, wholePointJpegs}
            pending.set(id, {message, resolve:resolvePage, reject:rejectPage})
            if (pending.size===1) dispatch()
          })
        }
        resolve({
          runtime: data.runtime,
          pageCount: data.count,
          close: abort,
          async rasterFile(number,width,height,format='png',rows=128) {
            if (!['png','pdf'].includes(format) ||
                ![width,height,rows].every(v=>Number.isInteger(v)&&v>0&&v<=16384) ||
                width*height>64000000 || width*Math.min(height,rows)>4000000)
              throw new RangeError('Invalid raster export')
            return render(number,true,true,null,{width,height,format,rows})
          },
          async *rasterBands(number,width,height,rows=128) {
            if (![width,height,rows].every(v=>Number.isInteger(v)&&v>0&&v<=16384) ||
                width*height>64000000 || width*Math.min(height,rows)>4000000)
              throw new RangeError('Invalid raster bands')
            for (let top=0;top<height;top+=rows) {
              const raster={width,height:Math.min(height-top,rows),fullHeight:height,top}
              yield {top,image:await render(number,true,true,null,raster)}
            }
          },
          async raster(number,width,height,{strict=false}={}) {
            if (![width,height].every(x=>Number.isInteger(x)&&x>0&&x<=16384) || width*height>4000000)
              throw new RangeError('Invalid raster size')
            try { return await render(number,true,true,null,{width,height}) }
            catch(error) {
              if (strict || !error.message.startsWith('Unsupported raster: ')) throw error
              return rasterFromSvg(await render(number,true,true),width,height)
            }
          },
          async page(number, {trace=false}={}) {
            return render(number, await (portableMode ??= probe()),false,null,null,{trace})
          },
          async text(number) {
            return render(number,true,false,null,null,{textOnly:true})
          },
          async pageRange(number) {
            return render(number,false,false,null,null,{rangeOnly:true})
          },
          async *pages(first=1,last=data.count) {
            if (!Number.isInteger(first) || !Number.isInteger(last) ||
                first<1 || last>data.count || first>last) throw new RangeError('Invalid page range')
            const portable=await (portableMode ??= probe())
            for (let n=first;n<=last;n++) yield await render(n,portable)
          },
          async pdf({first=1,last=data.count,font=null,srgbProfile=null,bookmarks=[]}={}) {
            if (!Number.isInteger(first) || first<1 || !Number.isInteger(last) || last<first || last>data.count)
              throw new RangeError('Invalid PDF page range')
            for (const resource of [font,srgbProfile])
              if (resource!==null && (!(resource instanceof Uint8Array) || resource.length>16777216))
                throw new TypeError('Expected a local font or profile up to 16 MiB')
            if (!Array.isArray(bookmarks) || bookmarks.length>100000) throw new RangeError('PDF bookmark limit')
            let units=0, previous=-1
            const outline=[]
            for (const {title,page,depth=0} of bookmarks) {
              if (!Number.isInteger(page) || page<1 || page>last-first+1 ||
                  !Number.isInteger(depth) || depth<0 || depth>65 || depth>previous+1 ||
                  typeof title!=='string' || title.length>256 || !title.trim() ||
                  /[\p{Cc}\p{Cs}\p{Bidi_Control}]/u.test(title) || (units+=title.length)>4194304)
                throw new RangeError('Invalid PDF bookmark')
              previous=depth
              outline.push({title,page,depth})
            }
            return render(first,true,true,{last,font,srgbProfile,bookmarks:outline})
          },
          async printSvg(number) {
            return serializePrint(await render(number,true,true))
          }
        })
      } catch (error) { close(error) }
    }
    try { worker.postMessage({runtime,file,cmykProfile,resources,axes,palette,variationSettings,sharedPhotos}) } catch (error) { close(error) }
  })
}
