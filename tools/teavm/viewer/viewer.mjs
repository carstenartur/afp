import {contents} from './outline.mjs'
import {inspect, inspectPage, attachPreview} from './inspector.mjs'
import {comparison} from './compare.mjs'
import {textSearch} from './text-search.mjs'
import {validationSource} from './validator.mjs'
import {openAfp} from './index.mjs'

const input = document.querySelector('#document')
const status = document.querySelector('output')
const pages = document.querySelector('main')
const nav = document.querySelector('.actions form')
const number = document.querySelector('[type=number]')
const previous = document.querySelector('#previous')
const next = document.querySelector('#next')
const cancel = document.querySelector('#cancel')
const panel = document.querySelector('#export')
const download = document.querySelector('#pdf')
const result = document.querySelector('#pdf-status')
const range = document.querySelector('#pdf-range')
const includeBookmarks = document.querySelector('#pdf-bookmarks')
const selection = document.querySelector('#pdf-selection')
let controller, handle, current, chosen, turn = 0
const outline = contents(show, choosePdf)
const search = textSearch(show)
const compare = comparison(takeOptions, show)

function choosePdf(scope) {
  if (!handle || download.disabled) return
  chosen = scope
  selection.textContent = scope.name+' · pages '+scope.first+'–'+scope.last
  selection.hidden = false
  range.value = 'selection'
  includeBookmarks.disabled = false
  includeBookmarks.checked = true
  result.textContent = ''
  panel.open = true
  range.focus()
  panel.scrollIntoView({block:'nearest'})
}
range.onchange = () => {
  result.textContent = ''
  includeBookmarks.disabled = range.value === 'page'
}

async function localResource(id) {
  const file = document.querySelector(id).files[0]
  if (!file) return null
  if (file.size > 16777216) throw new Error('Resource exceeds 16 MiB')
  return new Uint8Array(await file.arrayBuffer())
}

download.onclick = async () => {
  const doc = handle
  if (!doc) return
  const scope = range.value === 'selection' ? chosen : range.value === 'page' ?
    {first:current,last:current} : {first:1,last:doc.pageCount,index:-1}
  const {first,last} = scope
  const marks = includeBookmarks.checked && !includeBookmarks.disabled
  const signal = controller.signal
  download.disabled = range.disabled = includeBookmarks.disabled = true
  result.textContent = 'Exporting pages '+first+'–'+last+'…'
  try {
    const [font, srgbProfile] = await Promise.all([localResource('#pdf-font'), localResource('#pdf-icc')])
    if (handle !== doc) return
    const bookmarks = marks ? await outline.bookmarks(scope,signal) : []
    if (handle !== doc) return
    const blob = await doc.pdf({first,last,font,srgbProfile,bookmarks})
    if (handle !== doc) return
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    const suffix = range.value==='all' ? '' : '-'+first+(last===first?'':'-'+last)
    a.download = 'document'+suffix+(srgbProfile ? '-2b.pdf' : '.pdf')
    a.click()
    setTimeout(() => URL.revokeObjectURL(a.href), 60000)
    result.textContent = 'PDF created. Pages '+first+'–'+last+', '+bookmarks.length+' bookmarks.'
  } catch (error) {
    if (handle === doc) result.textContent = error.message
  } finally {
    if (handle === doc) {
      download.disabled = range.disabled = false
      includeBookmarks.disabled = range.value==='page'
    }
  }
}

function stop(message, keepFile = false) {
  compare.source(null)
  search.source(null)
  attachPreview(null,null)
  chosen = null
  range.value = 'all'
  selection.hidden = true
  selection.textContent = ''
  document.querySelector('#pdf-font').value = ''
  document.querySelector('#pdf-icc').value = ''
  range.disabled = includeBookmarks.disabled = includeBookmarks.checked = false
  panel.open = false
  if (!keepFile) {
    outline.source(null)
    inspect(null)
    validationSource(null)
  }
  if (keepFile) outline.ready(0)
  controller?.abort()
  controller = handle = undefined
  pages.replaceChildren()
  panel.hidden = nav.hidden = true
  result.textContent = ''
  download.disabled = false
  cancel.disabled = !keepFile
  status.textContent = message
}

async function show(n) {
  const doc = handle
  if (!doc || n < 1 || n > doc.pageCount) return
  number.disabled = previous.disabled = next.disabled = true
  pages.replaceChildren()
  const ticket = ++turn
  current = n
  outline.select(n)
  inspectPage(n)
  search.select(n)
  compare.select(n)
  number.value = n
  status.textContent = 'Rendering…'
  try {
    const page = await doc.page(n)
    if (handle !== doc || turn !== ticket) return
    page.setAttribute('aria-label', 'Page ' + n)
    pages.append(page)
    compare.select(n, page)
    status.textContent = 'Page ' + n + ' of ' + doc.pageCount
  } catch (error) {
    if (handle === doc && turn === ticket) status.textContent = error.message
  } finally {
    if (handle === doc && turn === ticket) {
      number.disabled = false
      previous.disabled = n === 1
      next.disabled = n === doc.pageCount
    }
  }
}

previous.onclick = () => show(current - 1)
next.onclick = () => show(current + 1)
nav.onsubmit = event => {
  event.preventDefault()
  if (!number.disabled) show(number.valueAsNumber)
}
cancel.onclick = () => stop('Closed')
input.onchange = () => {
  const file = input.files[0]
  if (!file) return
  input.value = ''
  openFile(file)
}

function takeOptions() {
  const picker = document.querySelector('#resources')
  const resources = Array.from(picker.files)
  picker.value = ''
  const profile = document.querySelector('#cmyk')
  const cmykProfile = profile.files[0]
  profile.value = ''
  const single = document.querySelector('#single').value.trim()
  const double = document.querySelector('#double').value.trim()
  const mixedFonts = single || double ? [{singleByte:Number(single), doubleByte:Number(double)}] : []
  return {sharedPhotos:true, cmykProfile, resources, mixedFonts,
    gocaNormalWidthPt:Number(document.querySelector('#gocaWidth').value.replace(',', '.'))}
}

async function openFile(file, example = false) {
  stop('Indexing document…')
  inspect(file)
  outline.source(file)
  validationSource(file, outline.findings)
  const active = controller = new AbortController()
  cancel.disabled = false
  try {
    const doc = await openAfp(file, {...takeOptions(),signal:active.signal})
    if (active.signal.aborted) return
    handle = doc
    attachPreview(doc,show)
    search.source(doc)
    compare.source(doc,file)
    number.max = doc.pageCount
    outline.ready(doc.pageCount)
    panel.hidden = nav.hidden = false
    await show(1)
    if (example && controller === active) outline.openExample()
  } catch (error) {
    if (controller === active) stop(error.message, true)
  }
}

// Only the packaged example can be opened by a link. Local files always
// require a file-picker action, and a pending example must not replace one.
async function example() {
  const active = controller = new AbortController()
  status.textContent = 'Opening example…'
  cancel.disabled = false
  try {
    const response = await fetch('./samples/meer.afp', {signal:active.signal})
    if (!response.ok) throw Error()
    const file = await response.blob()
    if (controller !== active) return
    await openFile(file, true)
  } catch {
    if (controller === active) stop('Cannot open the example.')
  }
}
if (location.search === '?sample=meer') example()
