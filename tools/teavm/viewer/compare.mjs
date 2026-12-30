// SPDX-License-Identifier: MIT
import {openAfp} from './index.mjs'
import {fields} from './fields.mjs'

// Scan at most one borrowed field per input. The structural check is independent
// of page rendering, so a group tag can differ even on identical looking pages.
const structure = new Set(['BDT','EDT','BNG','ENG','BPG','EPG','TLE','IEL','NOP'])
async function* records(file, active, job) {
  let page = 0
  for await (const field of fields(file, active)) {
    if (field.number > 2000000) throw Error('Field scan limit reached')
    if (field.name === 'BPG') page++
    if (job && !structure.has(field.name)) continue
    const closing = field.name === 'ENG' || field.name === 'EDT'
    yield {...field, page:field.page || (closing ? page : page + 1)}
  }
}

async function firstChange(a, b, active, job = false) {
  const left = records(a, active, job), right = records(b, active, job)
  while (active()) {
    const [x,y] = await Promise.all([left.next(), right.next()])
    if (!active() || x.done && y.done) return null
    const l = x.value, r = y.value
    if (!l || !r || l.id !== r.id || l.flags !== r.flags || l.length !== r.length ||
        l.body.some((byte,i) => byte !== r.body[i])) {
      const field = f => f ? (f.name === 'Unknown' ? f.id : f.name) : 'end'
      const name = field(l) === field(r) ? field(l) : field(l) + ' / ' + field(r)
      return {page:l?.page, message:name + ' differs at field ' + (l || r).number + ' of the ' +
        (l ? 'first' : 'second') + (job ? ' job' : ' page stream')}
    }
  }
}

function excerpt(a,b) {
  let i = 0
  while (i < a.length && a[i] === b[i]) i++
  const snippet = s => (i > 28 ? '…' : '') + s.slice(Math.max(0,i-28),i+40)
    .replace(/[\p{Cc}\p{Bidi_Control}]/gu,'·') + (s.length > i+40 ? '…' : '')
  return [snippet(a), snippet(b)]
}

function dimensions(svg) {
  const {width,height} = svg.viewBox.baseVal
  if (!(width > 0 && height > 0 && Number.isFinite(width + height))) throw Error('Missing page dimensions')
  return {width,height}
}

// Keep one scale in points for both pages. Never stretch a smaller page to fit.
async function rasterPair(first, second, n, svg, active) {
  const size = dimensions(svg)
  const other = dimensions(await second.page(n))
  if (!active()) return
  const w = Math.max(size.width,other.width), h = Math.max(size.height,other.height)
  const scale = Math.min(96/72, Math.sqrt(1500000/(w*h)), 4096/Math.max(w,h))
  const pixels = points => Math.max(1,Math.round(points*scale))
  const width = pixels(w), height = pixels(h)
  async function render(doc, box) {
    const x = pixels(box.width), y = pixels(box.height)
    const raw = await doc.raster(n,x,y)
    if (x === width && y === height) return raw
    const padded = new ImageData(width,height)
    padded.data.fill(255)
    for (let row = 0; row < y; row++)
      padded.data.set(raw.data.subarray(4*row*x,4*(row+1)*x),4*row*width)
    return padded
  }
  const [a,b] = await Promise.all([render(first,size),render(second,other)])
  return {a,b,dpi:Math.round(72*scale*10)/10,resize:size.width !== other.width || size.height !== other.height}
}

function rectangle(text, width, height) {
  if (!text.trim()) return [0,0,0,0]
  const parts = text.trim().split(/\s+/)
  if (parts.length !== 4 || parts.some(p => !/^\d{1,3}(?:\.\d+)?$/.test(p) || +p > 100)) return
  const [x,y,r,b] = parts.map((p,i) => Math.round(+p*(i%2 ? height : width)/100))
  if (x < r && y < b) return [x,y,r,b]
}

function differences(a,b,mask,threshold,[left,top,right,bottom]) {
  const {width,height} = a
  let count = 0
  for (let y = 0, i = 0; y < height; y++) {
    for (let x = 0; x < width; x++, i += 4) {
      const ignored = y >= top && y < bottom && x >= left && x < right
      const changed = !ignored && (Math.abs(a.data[i]-b.data[i]) > threshold ||
        Math.abs(a.data[i+1]-b.data[i+1]) > threshold || Math.abs(a.data[i+2]-b.data[i+2]) > threshold)
      if (changed) count++
      const faint = 127 + ((a.data[i]+2*a.data[i+1]+a.data[i+2]+4) >> 3)
      mask[i] = changed ? 208 : ignored ? 195 : faint
      mask[i+1] = changed ? 0 : ignored ? 224 : faint
      mask[i+2] = changed ? 91 : ignored ? 245 : faint
      mask[i+3] = 255
    }
  }
  return count
}

export function comparison(takeOptions, show) {
  const $ = id => document.getElementById('compare' + (id ? '-'+id : ''))
  const panel = $(), picker = $('file'), count = $('count'), tools = $('tools')
  const score = $('score'), info = $('info'), clear = $('clear'), text = $('text')
  const view = $('view'), split = $('split'), tolerance = $('tolerance'), ignore = $('ignore')
  const check = $('check'), outcome = $('structure'), jump = $('jump')
  const canvas = document.createElement('canvas')
  canvas.id = 'compare-canvas'
  canvas.setAttribute('role','img')
  const context = canvas.getContext('2d')
  let primary, source, candidate, file, controller, page, preview, pair, mask, request, scan

  function clearPage() {
    request = pair = mask = null
    canvas.remove()
    if (canvas.width) canvas.width = canvas.height = 0
    score.textContent = info.textContent = $('before').textContent = $('after').textContent = ''
    text.hidden = true
    text.open = false
  }

  function paint() {
    $('divider').hidden = view.value !== 'split'
    $('value').textContent = tolerance.value
    if (!pair) return
    const {a,b,resize,dpi} = pair
    const {width,height} = a
    const area = rectangle(ignore.value,width,height)
    ignore.setAttribute('aria-invalid',String(!area))
    if (!area) {
      canvas.remove()
      score.textContent = 'Enter left, top, right, bottom from 0 to 100 with a positive area, or clear the box.'
      return
    }
    const changed = differences(a,b,mask.data,+tolerance.value,area)
    const omitted = (area[2]-area[0])*(area[3]-area[1])
    score.textContent = 'Page '+page+' · '+changed+' changed pixels of '+(width*height-omitted)+
      ' checked at '+dpi+' dpi'+(omitted ? ' · '+omitted+' ignored' : '')+(resize ? ' · Page size differs' : '')
    canvas.setAttribute('aria-label',view.selectedOptions[0].textContent+' · '+score.textContent)
    canvas.classList.toggle('split',view.value === 'split')
    if (view.value === 'split') wipe()
    else context.putImageData(mask,0,0)
    if (!canvas.isConnected) document.querySelector('main').append(canvas)
  }
  function wipe() {
    if (!pair) return
    const {width,height} = canvas
    const edge = Math.round(width * split.value / 100)
    context.putImageData(pair.b,0,0)
    if (edge) context.putImageData(pair.a,0,0,0,0,edge,height)
    if (edge && edge < width) {
      context.fillStyle = '#075950'
      context.fillRect(edge,0,2,height)
    }
  }
  canvas.onpointerdown = canvas.onpointermove = event => {
    if (view.value !== 'split' || !event.isPrimary) return
    if (event.type === 'pointerdown') canvas.setPointerCapture(event.pointerId)
    else if (!canvas.hasPointerCapture(event.pointerId)) return
    const {left,width} = canvas.getBoundingClientRect()
    split.value = String(100*(event.clientX-left)/width)
    wipe()
  }

  async function comparePage() {
    clearPage()
    if (!preview || !candidate || !panel.open) return
    if (page > candidate.pageCount) {
      score.textContent = 'Page '+page+' is missing from the second job.'
      return
    }
    const task = request = {}
    const active = () => request === task && panel.open
    const n = page
    score.textContent = 'Comparing page '+n+'…'
    const slice = async (doc, blob) => {
      const {start,length} = await doc.pageRange(n)
      return blob.slice(start,start+length)
    }
    const compareFields = async () => {
      const [a,b] = await Promise.all([slice(primary,source),slice(candidate,file)])
      return firstChange(a,b,active)
    }
    const [image,words,fields] = await Promise.allSettled([
      rasterPair(primary,candidate,n,preview,active),
      Promise.all([primary.text(n),candidate.text(n)]),
      compareFields()
    ])
    if (!active()) return
    const [a,b] = words.value || []
    const changed = a !== b
    info.textContent = (words.status === 'rejected' ? 'Text unavailable' :
      changed ? 'Decoded text differs' : 'Decoded text matches') + ' · ' +
      (fields.status === 'rejected' ? 'Page fields unavailable' : fields.value?.message || 'Page fields match')
    if (changed) {
      const [before,after] = excerpt(a,b)
      $('before').textContent = before
      $('after').textContent = after
      text.hidden = false
    }
    if (image.status === 'rejected') {
      score.textContent = 'Page '+n+' · Raster comparison unavailable. '+image.reason.message
      return
    }
    pair = image.value
    canvas.width = pair.a.width
    canvas.height = pair.a.height
    mask = context.createImageData(canvas.width,canvas.height)
    paint()
  }

  function stopScan() {
    scan = null
    check.textContent = 'Check job structure and tags'
  }
  check.onclick = async () => {
    if (scan) {
      stopScan()
      outcome.textContent = 'Stopped.'
      return
    }
    const token = scan = {}
    const active = () => scan === token && panel.open
    check.textContent = 'Stop check'
    jump.hidden = true
    outcome.textContent = 'Checking document, group and page boundaries, tags and NOPs…'
    try {
      const change = await firstChange(source,file,active,true)
      if (!active()) return
      outcome.textContent = change?.message || 'Document, group and page boundaries, tags and NOPs match.'
      if (change?.page && change.page <= primary.pageCount) {
        jump.textContent = 'Show page '+change.page
        jump.onclick = () => show(change.page)
        jump.hidden = false
      }
    } catch (error) {
      if (active()) outcome.textContent = 'Check incomplete. '+error.message
    } finally {
      if (active()) stopScan()
    }
  }

  function reset() {
    controller?.abort()
    controller = candidate = file = null
    clearPage()
    stopScan()
    jump.hidden = clear.hidden = tools.hidden = $('divider').hidden = true
    jump.onclick = null
    picker.value = ignore.value = outcome.textContent = count.textContent = ''
    view.value = 'mask'
    ignore.removeAttribute('aria-invalid')
    split.value = '50'
    tolerance.value = $('value').textContent = '0'
  }

  picker.onchange = async () => {
    const selected = picker.files[0]
    if (!primary || !selected || !panel.open) return
    reset()
    const {signal} = controller = new AbortController()
    clear.hidden = false
    count.textContent = 'Opening second job…'
    try {
      const doc = await openAfp(selected,{...takeOptions(),signal})
      if (signal.aborted) return
      file = selected
      candidate = doc
      tools.hidden = false
      const extra = doc.pageCount - primary.pageCount
      const pages = n => n + (n === 1 ? ' page' : ' pages')
      count.textContent = 'First · '+pages(primary.pageCount)+' · Second · '+pages(doc.pageCount)+
        (extra ? ' · '+Math.abs(extra)+(extra > 0 ? ' extra' : ' missing')+' in second job' : '')
      comparePage()
    } catch (error) {
      if (!signal.aborted) {
        reset()
        count.textContent = 'Cannot open second job. '+error.message
      }
    }
  }
  clear.onclick = reset
  split.oninput = wipe
  view.onchange = tolerance.oninput = ignore.oninput = paint
  panel.ontoggle = () => { if (!panel.open) reset() }
  return {
    source(doc, blob) {
      reset()
      primary = doc
      source = blob
      preview = null
      panel.hidden = !doc
      panel.open = false
    },
    select(n, svg) {
      page = n
      preview = svg
      if (candidate) comparePage()
    }
  }
}
