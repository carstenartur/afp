// SPDX-License-Identifier: MIT
import {openAfp, openPpml} from './index.mjs'

const $ = id => document.getElementById(id)
const paper = $('paper'), number = $('number'), status = document.querySelector('output')
const samples = document.querySelectorAll('[data-id]')
const input = document.querySelector('[type=file]')
const recipient = $('recipient')
const tips = {
  reise:'Blättere zur Rückfahrt und vergleiche die Haltestellen.',
  stadt:'Lade die AFP-Datei herunter und öffne sie im Viewer.',
  meer:'Gib oben 1000 ein und bestätige mit der Eingabetaste.',
  muster:'Dokument 1 umfasst zwei Seiten. Dokument 2 beginnt auf Seite 3.'
}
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
  $('tip').textContent = ''
  $('recipients').hidden = true
  recipient.replaceChildren()
  $('save').hidden = false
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
  recipient.disabled = block
  $('fit').disabled = block || !paper.querySelector('svg')
  $('save').disabled = $('fit').disabled || $('save').hidden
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
  if (doc.documents) recipient.selectedIndex = doc.pageInfo(n).document - 1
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
      const id = button.dataset.id
      const filename = id + (id === 'muster' ? '.zip' : '.afp')
      const url = 'samples/'+filename
      const response = await fetch(url,{signal})
      if (!response.ok) throw new Error('Beispieldatei fehlt.')
      file = new File([await response.blob()],filename)
      if (signal.aborted) return
      $('tip').textContent = tips[id]
      $('sample').querySelector('span').textContent = id === 'muster' ? 'ZIP' : 'AFP'
      $('sample').href = url
      $('sample').download = file.name
      $('sample').hidden = false
    }
    $('name').textContent = file.name+' · '+Math.ceil(file.size/1024)+' KiB'
    const ppml = /\.(zip|ppml|xml)$/i.test(file.name)
    const doc = ppml ? await openPpml(file,{signal}) : await openAfp(file,{signal,sharedPhotos:true})
    if (signal.aborted) return
    if (!doc.pageCount) throw new Error('Keine Seiten gefunden.')
    documentHandle = doc
    if (ppml) {
      $('save').hidden = true
      const list = document.createDocumentFragment()
      for (const {first,last,number} of doc.documents) {
        const range = first === last ? 'Seite '+first : 'Seiten '+first+'–'+last
        list.append(new Option(number+' · '+range,first))
      }
      recipient.replaceChildren(list)
      $('recipients').hidden = false
    }
    number.max = doc.pageCount
    $('count').textContent = '/ '+doc.pageCount
    await show(1)
  } catch (error) {
    if (signal.aborted) return
    reset()
    message('Öffnen fehlgeschlagen. '+error.message,true)
    paper.append(Object.assign(document.createElement('p'),{textContent:'Wähle ein Beispiel oder eine andere Datei.'}))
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
recipient.onchange = () => show(Number(recipient.value))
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
// Match known buttons only. Neither paths nor resource URLs come from the query string.
const requested = new URLSearchParams(location.search).get('sample')
open(null,Array.from(samples).find(button=>button.dataset.id===requested) ?? samples[0])
