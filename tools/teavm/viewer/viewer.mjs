import {nativeExport} from './extract.mjs'
import {contents} from './outline.mjs'
import {inspect, inspectPage, attachPreview, traceObjects} from './inspector.mjs'
import {comparison} from './compare.mjs'
import {textSearch} from './text-search.mjs'
import {validationSource} from './validator.mjs'
import {openAfp, openPpml} from './index.mjs'

const extract = nativeExport()
const ppmlFile = document.querySelector('#ppml-file')
const ppmlIndex = document.querySelector('#ppml-index')
const ppmlDocument = document.querySelector('#ppml-document')
const ppmlPage = document.querySelector('#ppml-page')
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
  ppmlIndex.hidden = true
  ppmlDocument.replaceChildren()
  ppmlPage.textContent = ''
  extract(null)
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
  if (doc.pageInfo) {
    const info = doc.pageInfo(n)
    ppmlDocument.selectedIndex = info.document-1
    ppmlPage.textContent = [info.label || 'Page '+n,info.width+' × '+info.height+' pt',
      info.sources+' source'+(info.sources===1?'':'s'),...info.formats].join(' · ')
  } else {
    outline.select(n)
    inspectPage(n)
    search.select(n)
    compare.select(n)
  }
  number.value = n
  status.textContent = 'Rendering…'
  try {
    const page = doc.pageInfo ? await doc.page(n) : await doc.page(n,{trace:traceObjects()})
    if (handle !== doc || turn !== ticket) return
    page.setAttribute('aria-label', 'Page ' + n)
    pages.append(page)
    if (!doc.pageInfo) compare.select(n, page)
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

ppmlDocument.onchange = () => show(Number(ppmlDocument.value))
ppmlFile.onchange = async () => {
  const files = Array.from(ppmlFile.files)
  if (!files.length) return
  ppmlFile.value = ''
  stop('Reading PPML…')
  const active = controller = new AbortController()
  cancel.disabled = false
  try {
    const manifest = files.filter(f=>/\.(?:ppml|xml|zip)$/i.test(f.name))
    if (manifest.length !== 1) throw Error('Choose exactly one .ppml, .xml or .zip file.')
    const resources = new Map()
    for (const file of files) if (file !== manifest[0]) {
      if (resources.has(file.name)) throw Error('Duplicate resource name.')
      resources.set(file.name,file)
    }
    const doc = await openPpml(manifest[0],{resources,signal:active.signal})
    if (controller !== active) return
    handle = doc
    const list = document.createDocumentFragment()
    for (const item of doc.documents) {
      const title = 'Document '+item.number+(item.label ? ' · '+item.label : '')
      list.append(new Option(title+' · pages '+item.first+'–'+item.last,item.first))
    }
    ppmlDocument.replaceChildren(list)
    ppmlIndex.hidden = nav.hidden = false
    number.max = doc.pageCount
    await show(1)
  } catch (error) {
    if (controller === active) stop(error.message)
  }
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
  document.querySelector('#ppml').open = false
  stop('Indexing document…')
  inspect(file)
  outline.source(file)
  validationSource(file, outline.findings)
  const active = controller = new AbortController()
  cancel.disabled = false
  try {
    const options = takeOptions()
    const doc = await openAfp(file, {...options,signal:active.signal})
    if (active.signal.aborted) return
    handle = doc
    attachPreview(doc,show)
    search.source(doc)
    compare.source(doc,file)
    extract(file,doc,active.signal,()=>current,options.resources.length || options.mixedFonts.length || options.cmykProfile)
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
