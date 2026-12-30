// SPDX-License-Identifier: MIT
// Local PPML 3.0 image preview. No document-provided node or URL reaches the browser DOM.
const namespace = 'urn://www.podi.org/ppml/ppml3'
const xmlLimit = 8 << 20, fileLimit = 32 << 20, totalLimit = 64 << 20
const utf8 = new TextDecoder('utf-8', {fatal:true})

function requireValue(test, message) {
  if (!test) throw new Error('PPML '+message)
}

function path(name) {
  requireValue(typeof name === 'string' && name.length <= 127 && name.split('/').every(part =>
    part.length && part.length <= 31 && !/^[.]|[. ]$|[^ -~]|[\\:*?"<>|]/.test(part)), 'unsafe local path')
  return name
}

// A package can use data descriptors, so read sizes from the central directory.
const crcTable = Uint32Array.from({length:256}, (_, i) => {
  for (let k=0;k<8;k++) i = (i>>>1) ^ ((i&1) ? 0xedb88320 : 0)
  return i
})

async function unpack(input, resources, signal) {
  const names = new Set(), components = new Map(), files = new Map()
  let budget = totalLimit, xml
  function reserve(name, size, limit, directory=false) {
    requireValue(!names.has(path(name)) && names.size < 2048, 'duplicate or excessive package entries')
    names.add(name)
    // File and directory names must remain unambiguous on case-insensitive hosts.
    for (let i=0;i<=name.length;i++) if (i===name.length || name[i]==='/') {
      const prefix = name.slice(0,i), key = prefix.toLowerCase()
      const kind = prefix + (i<name.length || directory ? '/' : '')
      requireValue(!components.has(key) || components.get(key)===kind,'conflicting package paths')
      components.set(key,kind)
    }
    requireValue(size <= limit && (budget -= size) >= 0, 'package size limit')
  }
  requireValue(input instanceof Blob && input.size <= totalLimit, 'expected a local file up to 64 MiB')
  const signature = new Uint8Array(await input.slice(0,2).arrayBuffer())
  if (signature[0] === 80 && signature[1] === 75) {
    const bytes = new Uint8Array(await input.arrayBuffer())
    const view = new DataView(bytes.buffer)
    const word = i => view.getUint16(i,true), uint = i => view.getUint32(i,true)
    const end = bytes.length - 22
    requireValue(end >= 0 && uint(end) === 0x06054b50 && uint(end+4) === 0 && word(end+20) === 0 &&
      word(end+8) === word(end+10) && word(end+10) <= 2048, 'unsupported or incomplete ZIP')
    const central = uint(end+16)
    requireValue(central + uint(end+12) === end, 'invalid ZIP directory')
    const regions = []
    let cursor = central
    for (let i=0;i<word(end+10);i++) {
      signal?.throwIfAborted()
      requireValue(cursor+46 <= end && uint(cursor) === 0x02014b50, 'invalid ZIP entry')
      const flags = word(cursor+8), method = word(cursor+10), offset = uint(cursor+42)
      const compressed = uint(cursor+20), length = uint(cursor+24), expected = uint(cursor+16)
      requireValue(word(cursor+34)===0 && word(cursor+28)<=128,'invalid ZIP metadata')
      const n = word(cursor+28), name = utf8.decode(bytes.subarray(cursor+46,cursor+46+n))
      const directory = name.endsWith('/'), manifest = /\.ppml$/i.test(name)
      const mode = uint(cursor+38)>>>28
      requireValue((word(cursor+4)>>>8)!==3 || !mode || mode===(directory?4:8), 'invalid ZIP file type')
      requireValue(!(flags & ~(method === 0 ? 0x800 : 0x80e)) && (method === 0 || method === 8) &&
        offset+30 <= central && uint(offset) === 0x04034b50 && flags === word(offset+6) &&
        method === word(offset+8) && n === word(offset+26) &&
        name === utf8.decode(bytes.subarray(offset+30,offset+30+n)), 'unsupported ZIP entry')
      const start = offset+30+n+word(offset+28)
      cursor += 46+n+word(cursor+30)+word(cursor+32)
      requireValue(cursor <= end && start+compressed <= central, 'truncated ZIP entry')
      let next = start+compressed
      let record = offset+14
      if (flags & 8) {
        if (next+4<=central && uint(next)===0x08074b50) next+=4
        record = next
        next+=12
      }
      requireValue(next<=central && uint(record)===expected && uint(record+4)===compressed &&
        uint(record+8)===length,'inconsistent ZIP sizes or checksums')
      regions.push([offset,next])
      reserve(directory ? name.slice(0,-1) : name,length,directory ? 0 : manifest ? xmlLimit : fileLimit,directory)
      const raw = bytes.subarray(start,start+compressed)
      let data = raw
      if (method === 8) {
        const reader = new Blob([raw]).stream().pipeThrough(new DecompressionStream('deflate-raw')).getReader()
        data = new Uint8Array(length)
        let used = 0
        try {
          while (true) {
            signal?.throwIfAborted()
            const {done,value} = await reader.read()
            if (done) break
            requireValue(used+value.length <= length, 'ZIP expansion limit')
            data.set(value,used)
            used += value.length
          }
          requireValue(used === length, 'incomplete ZIP data')
        } finally { await reader.cancel() }
      }
      requireValue(data.length === length, 'incorrect ZIP entry size')
      let crc = -1
      for (const byte of data) crc = (crc>>>8) ^ crcTable[(crc^byte)&255]
      requireValue((~crc>>>0) === expected, 'ZIP checksum mismatch')
      if (directory) continue
      if (manifest) {
        requireValue(!xml && !name.includes('/'), 'Packaging §4.2 expected one top-level .ppml file')
        xml = data
      } else files.set(name,data)
    }
    let previous = 0
    for (const [offset,next] of regions.sort((a,b)=>a[0]-b[0])) {
      requireValue(offset===previous,'overlapping or unlisted ZIP content')
      previous = next
    }
    requireValue(cursor === end && previous===central && xml, 'missing manifest or incomplete ZIP directory')
  } else {
    requireValue(input.size <= xmlLimit, 'XML exceeds 8 MiB')
    budget -= input.size
    xml = new Uint8Array(await input.arrayBuffer())
  }
  for (const [name,blob] of resources) {
    signal?.throwIfAborted()
    requireValue(blob instanceof Blob, 'expected local resource Blob')
    reserve(name,blob.size,fileLimit)
    files.set(name,new Uint8Array(await blob.arrayBuffer()))
  }
  return {xml:utf8.decode(xml),files}
}

// Each row defines attributes and permitted children of the supported subset.
const formats = new Set(['image/jpeg','image/png','image/tiff','application/pdf','application/postscript','application/vnd.ibm.modcap'])
const definitions = new Map()
const containers = 'PAGE_DESIGN REUSABLE_OBJECT REUSABLE_INTERNAL_DATA '
function define(names, section, attrs='', children='') {
  for (const name of names.split(' ')) definitions.set(name, {section,attrs:attrs.split(' '),children:children.split(' ')})
}
define('PPML',3,'Version Creator Label Class CreationDate ResourcesIncluded SheetLayoutIncluded',containers+'CONFORMANCE JOB DOCUMENT_SET')
define('DOCUMENT_SET JOB',4,'Label Class DocumentCount',containers+'DOCUMENT')
define('DOCUMENT',5,'Label Class DocumentCopies PageCount',containers+'PAGE')
define('PAGE',6,'Label Class',containers+'MARK')
define('PAGE_DESIGN',7,'TrimBox BleedBox')
define('CONFORMANCE',8,'Subset Level')
define('MARK',9,'Position BlendMode','VIEW MARK OCCURRENCE_REF OBJECT')
define('VIEW',10,'','TRANSFORM CLIP_RECT')
define('TRANSFORM',11,'Matrix')
define('CLIP_RECT',12,'Rectangle')
define('OBJECT',13,'Class Position BlendMode','SOURCE VIEW')
define('SOURCE',14,'Format Dimensions ClippingBox Transparency','INTERNAL_DATA EXTERNAL_DATA INTERNAL_DATA_REF')
define('EXTERNAL_DATA',16,'Src Checksum ChecksumType SourceUsage')
define('INTERNAL_DATA',18,'Label Creator Encoding CharacterSet')
define('REUSABLE_INTERNAL_DATA',19,'Label Creator Encoding CharacterSet Name Format')
define('INTERNAL_DATA_REF',20,'Ref')
define('REUSABLE_OBJECT',21,'','MARK OBJECT VIEW OCCURRENCE_LIST')
define('OCCURRENCE_LIST',22,'','OCCURRENCE')
define('OCCURRENCE',23,'Name Scope BlendMode','VIEW')
define('OCCURRENCE_REF',24,'Ref')

function check(node, ok, reason) {
  if (!ok) throw new Error('PPML 3.0 §7.'+definitions.get(node.localName).section+' '+node.localName+' — '+reason)
}
function need(node, key) {
  const value = node.getAttribute(key)
  check(node,value?.trim(),'expected '+key)
  return value
}
function numbers(node,key,count) {
  const parts = need(node,key).trim().split(/\s+/)
  check(node,parts.length === count && parts.every(p => /^[+-]?(?:\d+|(?:\d+\.\d*|\.\d+)(?:[eE][+-]?\d+)?)$/.test(p)
    && Math.abs(+p) <= 100000), 'invalid '+key)
  const values = parts.map(Number)
  if (count === 4) check(node,values[0]<values[2] && values[1]<values[3], 'empty '+key)
  return values
}

function parse(xml) {
  requireValue(!/<!DOCTYPE|<!ENTITY|<\?(?!xml\s)/i.test(xml), 'DTD, entities and processing instructions disabled')
  requireValue(!/^<\?xml\s[^?]*encoding\s*=\s*["'](?!utf-8["'])/i.test(xml), 'expected UTF-8 XML')
  let tags = 0
  for (const ch of xml) if (ch === '<') requireValue(++tags <= 200000,'XML tag limit')
  const root = new DOMParser().parseFromString(xml,'application/xml').documentElement
  requireValue(root?.localName === 'PPML', '§7.3 expected PPML root and well-formed XML')
  let count = 0
  function visit(n,depth) {
    const k = n.localName, spec = definitions.get(k)
    requireValue(n.namespaceURI === namespace && spec, '§7 unsupported namespace or instruction')
    requireValue(depth <= 32 && ++count <= 100000 && n.attributes.length <= 24,'XML structure limit')
    for (const a of n.attributes) {
      if (a.namespaceURI === 'http://www.w3.org/2000/xmlns/' ||
          (a.namespaceURI === 'http://www.w3.org/2001/XMLSchema-instance' && a.localName === 'schemaLocation')) continue
      check(n,!a.namespaceURI && spec.attrs.includes(a.name) && a.value.length <= 1024,'unsupported attribute')
    }
    const names = []
    for (const child of n.childNodes) {
      if (child.nodeType === 1) {
        check(n,spec.children.includes(child.localName),'unexpected child')
        visit(child,depth+1)
        names.push(child.localName)
      } else if (child.nodeType === 3 || child.nodeType === 4) {
        check(n,k.endsWith('INTERNAL_DATA') || !child.data.trim(),'unexpected text')
      }
    }
    if (k === 'SOURCE' || k === 'REUSABLE_INTERNAL_DATA')
      check(n,formats.has(need(n,'Format')),'unknown Format')
    const sequence = names.join(' ')
    const only = (key,value) => check(n,(n.getAttribute(key) ?? value) === value,'expected '+key+'='+value)
    function declared(key,tag) {
      if (!n.hasAttribute(key)) return
      const value = need(n,key)
      check(n,/^[+-]?\d+$/.test(value) && Number(value)===names.filter(name=>name===tag).length,'incorrect '+key)
    }
    switch (k) {
      case 'PPML':
        check(n,need(n,'Version') === '3.0','expected Version 3.0')
        check(n,['Yes','No'].includes(n.getAttribute('ResourcesIncluded') ?? 'No'),'invalid ResourcesIncluded')
        only('SheetLayoutIncluded','No')
        break
      case 'JOB': case 'DOCUMENT_SET': declared('DocumentCount','DOCUMENT'); break
      case 'CONFORMANCE':
        need(n,'Subset')
        if (n.hasAttribute('Level')) need(n,'Level')
        break
      case 'DOCUMENT': declared('PageCount','PAGE'); only('DocumentCopies','1'); break
      case 'EXTERNAL_DATA':
        check(n,['Single','Multiple','Unknown'].includes(n.getAttribute('SourceUsage') ?? 'Unknown'),'invalid SourceUsage')
        break
      case 'PAGE_DESIGN':
        if (n.hasAttribute('BleedBox')) {
          const t = numbers(n,'TrimBox',4), b = numbers(n,'BleedBox',4)
          check(n,b[0]<=t[0] && b[1]<=t[1] && b[2]>=t[2] && b[3]>=t[3],'BleedBox must contain TrimBox')
        }
        break
      case 'MARK':
        only('BlendMode','Normal')
        check(n,/^(?:VIEW OBJECT(?: OBJECT)*|(?:MARK|OBJECT|OCCURRENCE_REF)(?: (?:MARK|OBJECT|OCCURRENCE_REF))*)$/.test(sequence),'invalid MARK order')
        break
      case 'OBJECT':
        only('BlendMode','Normal')
        check(n,/^(SOURCE|VIEW SOURCE|SOURCE VIEW)$/.test(sequence),'expected one SOURCE')
        break
      case 'VIEW':
        check(n,['','TRANSFORM','CLIP_RECT','TRANSFORM CLIP_RECT'].includes(sequence),'expected TRANSFORM before CLIP_RECT')
        break
      case 'SOURCE':
        only('Transparency','None')
        check(n,names.length,'missing data')
        break
      case 'REUSABLE_OBJECT':
        check(n,/^(MARK|OBJECT)( (MARK|OBJECT))*( VIEW)? OCCURRENCE_LIST$/.test(sequence),'invalid object definition')
        break
      case 'OCCURRENCE_LIST': check(n,names.length,'missing occurrence'); break
      case 'OCCURRENCE':
        only('BlendMode','Normal')
        check(n,names.length <= 1,'duplicate VIEW')
        break
    }
    if (spec.children.includes('PAGE_DESIGN')) {
      const declarations = names.filter(x=>x==='CONFORMANCE').length
      check(n,names.lastIndexOf('CONFORMANCE') < declarations,'CONFORMANCE must precede design and content')
      check(n,names.lastIndexOf('PAGE_DESIGN') <= declarations,'PAGE_DESIGN must precede content')
      check(n,k === 'PAGE' || k === 'PPML' || names.some(x=>x!=='PAGE_DESIGN'),'missing content')
    }
  }
  visit(root,1)
  return root
}

function decode(n) {
  check(n,(n.getAttribute('CharacterSet') ?? 'utf-8').toLowerCase() === 'utf-8','unsupported character set')
  const enc = n.getAttribute('Encoding') ?? 'None'
  if (enc === 'None') return new TextEncoder().encode(n.textContent)
  check(n,enc.toLowerCase() === 'base64','expected Base64 or None')
  try { return Uint8Array.from(atob(n.textContent),c=>c.charCodeAt(0)) }
  catch { check(n,false,'invalid Base64') }
}

async function resolve(root, files, signal) {
  const pages = [], documents = [], scopes = [], shared = new Map()
  let expanded = 0, copied = 0, hashed = 0
  async function external(n) {
    const src = need(n,'Src')
    check(n,!/[?#\s]/.test(src),'expected local path without query or fragment')
    let decoded
    try { decoded = decodeURIComponent(src) }
    catch { check(n,false,'invalid path encoding') }
    const bytes = files.get(path(decoded.replace(/^\.\//,'')))
    check(n,bytes,'missing local resource, check name and case')
    if (n.hasAttribute('Checksum') || n.hasAttribute('ChecksumType')) {
      check(n,n.getAttribute('ChecksumType') === 'SHA-256' && (hashed+=bytes.length) <= 128<<20,
        'only SHA-256 up to 128 MiB is supported')
      const hash = new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))
      check(n,Array.from(hash,v=>v.toString(16).padStart(2,'0')).join('') === need(n,'Checksum').toLowerCase(),'checksum mismatch')
    }
    return bytes
  }
  async function source(n) {
    const format = need(n,'Format'), [w,h] = numbers(n,'Dimensions',2)
    check(n,w>0 && h>0,'expected positive Dimensions')
    const parts = []
    let size = 0
    for (const c of n.children) {
      let bytes
      if (c.localName === 'EXTERNAL_DATA') bytes = await external(c)
      else if (c.localName === 'INTERNAL_DATA') bytes = decode(c)
      else {
        const data = shared.get(need(c,'Ref'))
        check(c,data?.format === format,'missing or incompatible data')
        bytes = data.bytes
      }
      check(n,(size+=bytes.length) <= fileLimit, 'resource size limit')
      parts.push(bytes)
    }
    let bytes = parts[0]
    if (parts.length > 1) {
      check(n,(copied+=size) <= totalLimit,'combined resource limit')
      bytes = new Uint8Array(size)
      let offset=0
      for (const part of parts) { bytes.set(part,offset); offset+=part.length }
    }
    return {format,bytes,w,h,clip:n.hasAttribute('ClippingBox') && numbers(n,'ClippingBox',4)}
  }
  // Bind once, in declaration order. Reused subtrees cannot see later declarations.
  async function bind(n) {
    const group = {children:[]}
    if (['OBJECT','MARK'].includes(n.localName)) group.position = numbers(n,'Position',2)
    for (const c of n.children) {
      switch (c.localName) {
        case 'VIEW':
          for (const item of c.children) {
            if (item.localName === 'TRANSFORM') {
              const m = group.matrix = numbers(item,'Matrix',6)
              check(item,m[0]*m[3] !== m[1]*m[2],'singular matrix')
            } else group.clip = numbers(item,'Rectangle',4)
          }
          break
        case 'OBJECT': case 'MARK': group.children.push(await bind(c)); break
        case 'SOURCE': group.children.push(await source(c)); break
        case 'OCCURRENCE_REF': {
          const ref = need(c,'Ref'), entry = scopes.find(s=>s.names.has(ref))
          check(c,entry,'expected a preceding visible occurrence')
          group.children.push(entry.names.get(ref))
          break
        }
      }
    }
    return group
  }
  async function walk(n,trim,doc) {
    const kind = {DOCUMENT_SET:'DocSet', JOB:'DocSet',DOCUMENT:'Document',PAGE:'Page',PPML:'PPML'}[n.localName]
    scopes.unshift({kind,names:new Map()})
    const content = []
    if (kind === 'Document') {
      doc = {number:documents.length+1,label:n.getAttribute('Label') ?? '',first:pages.length+1}
      documents.push(doc)
    }
    for (const c of n.children) {
      signal?.throwIfAborted()
      switch (c.localName) {
        case 'CONFORMANCE': break // A producer declaration does not change validation.
        case 'PAGE_DESIGN': trim = numbers(c,'TrimBox',4); break
        case 'MARK': content.push(await bind(c)); break
        case 'REUSABLE_INTERNAL_DATA': {
          const name = need(c,'Name')
          check(c,!shared.has(name),'duplicate data name')
          shared.set(name,{format:need(c,'Format'),bytes:decode(c)})
          break
        }
        case 'REUSABLE_OBJECT': {
          const body = await bind(c)
          for (const occ of c.lastElementChild.children) {
            const name = need(occ,'Name'), scope = occ.getAttribute('Scope') ?? kind
            const owner = scopes.find(s=>s.kind===(scope==='Job'?'DocSet':scope))
            check(occ,owner && !owner.names.has(name),'invalid scope or duplicate occurrence')
            const group = await bind(occ)
            group.children.push(body)
            owner.names.set(name,group)
          }
          break
        }
        default: await walk(c,trim,doc)
      }
    }
    if (kind === 'Page') {
      check(n,trim,'missing PAGE_DESIGN')
      const media = new Set()
      let sources = 0
      function measure(entry,depth) {
        check(n,depth <= 64 && ++expanded <= 200000,'expanded content limit')
        if (entry.format) {
          check(n,++sources <= 8192,'page source limit')
          if (entry.bytes.length) media.add(entry.format)
        } else for (const child of entry.children) measure(child,depth+1)
      }
      for (const group of content) measure(group,0)
      pages.push({trim,content,info:Object.freeze({document:doc.number,documentLabel:doc.label,label:n.getAttribute('Label') ?? '',
        width:trim[2]-trim[0],height:trim[3]-trim[1],sources,formats:Object.freeze([...media])})})
    }
    if (kind === 'Document') {
      doc.last = pages.length
      check(n,doc.first<=doc.last,'empty document')
      Object.freeze(doc)
    }
    scopes.shift()
  }
  await walk(root)
  requireValue(pages.length,'expected at least one page')
  return {pages,documents:Object.freeze(documents)}
}

// Inspect dimensions before decoding. Never give the image decoder markup or arbitrary MIME types.
function imageSize(bytes,format) {
  const view = new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength)
  if (format === 'image/png' && bytes.length >= 33 && view.getUint32(0) === 0x89504e47 &&
      view.getUint32(4) === 0x0d0a1a0a && view.getUint32(8) === 13 && view.getUint32(12) === 0x49484452) {
    for (let k=33;k+12<=bytes.length;k+=12+view.getUint32(k))
      requireValue(view.getUint32(k+4)!==0x6163544c,'animated PNG unsupported')
    return [view.getUint32(16),view.getUint32(20)]
  }
  if (format === 'image/jpeg' && bytes.length >= 2 && view.getUint16(0) === 0xffd8) {
    let k=2
    while (k+9<=bytes.length && bytes[k++]===255) {
      while (bytes[k]===255) k++
      if (k+8>bytes.length) break
      const tag = bytes[k++], size = view.getUint16(k)
      if (size<2 || k+size>bytes.length || tag===0xda) break
      if ([0xc0,0xc1,0xc2].includes(tag) && size>=8)
        return [view.getUint16(k+5),view.getUint16(k+3)]
      k+=size
    }
  }
  throw new Error('PPML §7.14 invalid or unsupported image')
}

function element(parent, name, attributes={}) {
  const node = document.createElementNS('http://www.w3.org/2000/svg',name)
  for (const [k,v] of Object.entries(attributes)) node.setAttribute(k,v)
  parent?.append(node)
  return node
}

async function render({trim,content,info}, image, active) {
  for (const format of info.formats) requireValue(['image/jpeg','image/png'].includes(format),
    '§7.14 browser preview requires JPEG or PNG. Unsupported format: '+format)
  const {width,height} = info
  const svg = element(null,'svg',{width:width+'pt',height:height+'pt',viewBox:'0 0 '+width+' '+height,overflow:'hidden'})
  const defs = element(svg,'defs'), prefix = 'clip'+crypto.randomUUID()
  let clips = 0
  async function draw(parent,entry) {
    active()
    if (entry.format && !entry.bytes.length) return // §7.14.4 empty variable data
    let node = parent
    if (entry.position) node = element(node,'g',{transform:'translate('+entry.position.join(' ')+')'})
    if (entry.clip) {
      const [x,y,x2,y2] = entry.clip, id = prefix+'_'+(++clips)
      element(element(defs,'clipPath',{id}),'rect',{x,y,width:x2-x,height:y2-y})
      node = element(node,'g',{'clip-path':'url(#'+id+')'})
    }
    if (entry.matrix) node = element(node,'g',{transform:'matrix('+entry.matrix.join(' ')+')'})
    if (entry.format) {
      const href = await image(entry)
      element(node,'image',{href,width:entry.w,height:entry.h,preserveAspectRatio:'none',
        transform:'matrix(1 0 0 -1 0 '+entry.h+')'})
    } else for (const child of entry.children) await draw(node,child)
  }
  const sheet = element(svg,'g',{transform:'matrix(1 0 0 -1 '+(-trim[0])+' '+trim[3]+')'})
  for (const entry of content) await draw(sheet,entry)
  active()
  return svg
}

/** Read the supported local PPML 3.0 subset. Page numbers start at one. */
export async function openPpml(input,{resources=new Map(),signal}={}) {
  signal?.throwIfAborted()
  const {xml,files} = await unpack(input,resources,signal)
  signal?.throwIfAborted()
  const {pages,documents} = await resolve(parse(xml),files,signal)
  signal?.throwIfAborted()
  const cache = new Map(), pageCount = pages.length
  let closed = false
  function active() {
    signal?.throwIfAborted()
    requireValue(!closed,'preview closed')
  }
  function lookup(number) {
    active()
    if (!Number.isInteger(number) || number<1 || number>pageCount) throw new RangeError('Invalid PPML page')
    return pages[number-1]
  }
  async function image({bytes,format},budget) {
    if (!budget.images.has(bytes)) {
      const [w,h] = cache.get(bytes)?.size ?? imageSize(bytes,format)
      requireValue(w && h && w<=16384 && h<=16384 && (budget.pixels+=w*h)<=16000000 &&
        budget.images.size<1024, 'page image budget exceeded')
      budget.images.add(bytes)
      if (!cache.has(bytes)) {
        const url = URL.createObjectURL(new Blob([bytes],{type:format}))
        const img = new Image()
        img.src = url
        cache.set(bytes,{url,format,size:[w,h],ready:img.decode()})
      }
    }
    const asset = cache.get(bytes)
    requireValue(asset.format===format,'conflicting image formats')
    await asset.ready
    active()
    return asset.url
  }
  function close() {
    closed = true
    signal?.removeEventListener('abort',close)
    for (const entry of cache.values()) URL.revokeObjectURL(entry.url)
    cache.clear()
    pages.length = 0
  }
  signal?.addEventListener('abort',close,{once:true})
  return Object.freeze({pageCount,documents,close,
    pageInfo(number) { return lookup(number).info },
    async page(number) {
      const budget = {images:new Set(),pixels:0}
      return render(lookup(number),entry=>image(entry,budget),active)
    }})
}
