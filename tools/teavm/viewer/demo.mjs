import {openAfp} from './index.mjs'

const $ = id => document.getElementById(id)
const paper = $('paper'), number = $('number'), status = document.querySelector('output')
const samples = document.querySelectorAll('[data-id]')
const input = document.querySelector('[type=file]')
let active, documentHandle, page, zoom, busy

function message(text,error=false) {
  status.textContent = text
  status.classList.toggle('error',error)
}

function reset() {
  active?.abort()
  active = documentHandle = undefined
  busy = false
  page = 1
  zoom = 1
  number.value = 1
  $('count').textContent = '/ –'
  $('name').textContent = $('stats').textContent = ''
  $('sample').hidden = true
  $('sample').removeAttribute('href')
  paper.replaceChildren()
  for (const button of samples) button.setAttribute('aria-pressed','false')
  controls()
}

function controls() {
  const block = !documentHandle || busy
  $('prev').disabled = block || page===1
  $('next').disabled = block || page===documentHandle.pageCount
  $('close').disabled = !active
  number.disabled = block
  $('save').disabled = $('fit').disabled = block || !paper.querySelector('svg')
  $('minus').disabled = $('fit').disabled || zoom<=0.5
  $('plus').disabled = $('fit').disabled || zoom>=5
  $('fit').textContent = Math.round(zoom*100)+' %'
}

function resize() {
  const svg = paper.querySelector('svg')
  if (!svg) return
  const {width,height} = svg.viewBox.baseVal
  const margin = 2*parseFloat(getComputedStyle(paper).paddingLeft)
  const scale = Math.min((paper.clientWidth-margin)/width,(paper.clientHeight-margin)/height)*zoom
  svg.style.width = width*scale+'px'
  svg.style.height = height*scale+'px'
}
new ResizeObserver(resize).observe(paper)
for (const [id,delta] of [['plus',.25],['minus',-.25],['fit',0]]) {
  $(id).onclick = () => {
    zoom = delta ? zoom+delta : 1
    resize()
    controls()
  }
}
$('full').hidden = !document.fullscreenEnabled
$('full').onclick = async () => {
  try {
    if (document.fullscreenElement) await document.exitFullscreen()
    else await $('stage').requestFullscreen()
  } catch { message('Vollbild ist hier nicht verfügbar.',true) }
}

async function show(n) {
  const doc = documentHandle
  if (busy || !doc || !Number.isInteger(n) || n<1 || n>doc.pageCount) return
  busy = true
  page = n
  number.value = n
  paper.replaceChildren()
  message('Seite wird aufgebaut …')
  controls()
  const start = performance.now()
  try {
    const svg = await doc.page(n)
    if (doc!==documentHandle) return
    const box = svg.viewBox.baseVal
    $('stats').textContent = Math.round(box.width)+' × '+Math.round(box.height)+' pt · '+
      Math.round(performance.now()-start)+' ms'
    svg.setAttribute('aria-label','Seite '+n)
    paper.replaceChildren(svg)
    paper.scrollTo(0,0)
    resize()
    message('Seite '+n+' von '+doc.pageCount)
  } catch (error) {
    if (doc===documentHandle) {
      $('stats').textContent = ''
      message('Seite '+n+' konnte nicht angezeigt werden. '+error.message,true)
    }
  } finally {
    if (doc===documentHandle) {
      busy = false
      controls()
    }
  }
}

async function open(file,button) {
  reset()
  const controller = active = new AbortController()
  const {signal} = controller
  controls()
  message('Dokument wird eingelesen …')
  try {
    if (button) {
      button.setAttribute('aria-pressed','true')
      const url = 'samples/'+button.dataset.id+'.afp'
      const response = await fetch(url,{signal})
      if (!response.ok) throw new Error('Beispieldatei fehlt.')
      file = new File([await response.blob()],button.dataset.id+'.afp')
      if (signal.aborted) return
      $('sample').href = url
      $('sample').download = file.name
      $('sample').hidden = false
    }
    $('name').textContent = file.name+' · '+Math.ceil(file.size/1024)+' KiB'
    const doc = await openAfp(file,{signal,sharedPhotos:true})
    if (signal.aborted) return
    if (!doc.pageCount) throw new Error('Keine Seiten gefunden.')
    documentHandle = doc
    number.max = doc.pageCount
    $('count').textContent = '/ '+doc.pageCount
    await show(1)
  } catch (error) {
    if (signal.aborted) return
    reset()
    message('Öffnen fehlgeschlagen. '+error.message,true)
    paper.append(Object.assign(document.createElement('p'),{textContent:'Wähle ein Beispiel oder eine andere AFP-Datei.'}))
  }
}

$('save').onclick = async () => {
  const doc = documentHandle
  busy = true
  controls()
  try {
    const xml = await doc.printSvg(page)
    if (doc!==documentHandle) return
    const a = document.createElement('a')
    a.download = 'afp-seite-'+page+'.svg'
    a.href = URL.createObjectURL(new Blob([xml],{type:'image/svg+xml'}))
    a.click()
    setTimeout(()=>URL.revokeObjectURL(a.href),30000)
    message('SVG für Seite '+page+' erstellt.')
  } catch (error) {
    if (doc===documentHandle) message('SVG-Export fehlgeschlagen. '+error.message,true)
  } finally {
    if (doc===documentHandle) {
      busy = false
      controls()
    }
  }
}
$('prev').onclick = () => show(page-1)
$('next').onclick = () => show(page+1)
document.querySelector('form').onsubmit = event => {
  event.preventDefault()
  show(number.valueAsNumber)
}
$('close').onclick = () => {
  reset()
  message('Dokument geschlossen.')
}
input.onchange = () => {
  if (input.files.length) open(input.files[0])
  input.value = ''
}
for (const button of samples) button.onclick = () => open(null,button)
window.ondragover = event => {
  event.preventDefault()
  document.body.classList.add('drag')
}
window.ondragleave = event => {
  if (!event.relatedTarget) document.body.classList.remove('drag')
}
window.ondrop = event => {
  event.preventDefault()
  document.body.classList.remove('drag')
  if (event.dataTransfer.files.length) open(event.dataTransfer.files[0])
}
open(null,samples[0])
