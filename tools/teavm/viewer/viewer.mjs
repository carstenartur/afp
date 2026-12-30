import {inspect} from './inspector.mjs'
import {validationSource} from './validator.mjs'
import {openAfp} from './index.mjs'

const input = document.querySelector('#document')
const status = document.querySelector('output')
const pages = document.querySelector('main')
const nav = document.querySelector('form')
const number = document.querySelector('[type=number]')
const previous = document.querySelector('#previous')
const next = document.querySelector('#next')
const cancel = document.querySelector('#cancel')
const panel = document.querySelector('#export')
const download = document.querySelector('#pdf')
const result = document.querySelector('#pdf-status')
let controller, handle, current

async function localResource(id) {
  const file = document.querySelector(id).files[0]
  if (!file) return null
  if (file.size > 16777216) throw new Error('Resource exceeds 16 MiB')
  return new Uint8Array(await file.arrayBuffer())
}

download.onclick = async () => {
  const doc = handle
  if (!doc) return
  download.disabled = true
  result.textContent = 'Exporting ' + doc.pageCount + ' pages…'
  try {
    const [font, srgbProfile] = await Promise.all([localResource('#pdf-font'), localResource('#pdf-icc')])
    if (handle !== doc) return
    const blob = await doc.pdf({font, srgbProfile})
    if (handle !== doc) return
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = srgbProfile ? 'document-2b.pdf' : 'document.pdf'
    a.click()
    setTimeout(() => URL.revokeObjectURL(a.href), 60000)
    result.textContent = 'PDF created.'
  } catch (error) {
    if (handle === doc) result.textContent = error.message
  } finally {
    if (handle === doc) download.disabled = false
  }
}

function stop(message, keepFile = false) {
  if (!keepFile) {
    inspect(null)
    validationSource(null)
  }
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
  current = n
  number.value = n
  status.textContent = 'Rendering…'
  try {
    const page = await doc.page(n)
    if (handle !== doc) return
    page.setAttribute('aria-label', 'Page ' + n)
    pages.append(page)
    status.textContent = 'Page ' + n + ' of ' + doc.pageCount
  } catch (error) {
    if (handle === doc) status.textContent = error.message
  } finally {
    if (handle === doc) {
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
input.onchange = async () => {
  const file = input.files[0]
  if (!file) return
  input.value = ''
  const picker = document.querySelector('#resources')
  const resources = Array.from(picker.files)
  picker.value = ''
  const profile = document.querySelector('#cmyk')
  const cmykProfile = profile.files[0]
  profile.value = ''
  stop('Indexing document…')
  inspect(file)
  validationSource(file)
  const active = controller = new AbortController()
  cancel.disabled = false
  try {
    const single = document.querySelector('#single').value.trim()
    const double = document.querySelector('#double').value.trim()
    const mixedFonts = single || double ? [{singleByte:Number(single), doubleByte:Number(double)}] : []
    const doc = await openAfp(file, {sharedPhotos:true, signal:active.signal, cmykProfile, resources, mixedFonts,
      gocaNormalWidthPt:Number(document.querySelector('#gocaWidth').value.replace(',', '.'))})
    if (active.signal.aborted) return
    handle = doc
    number.max = doc.pageCount
    panel.hidden = nav.hidden = false
    await show(1)
  } catch (error) {
    if (controller === active) stop(error.message, true)
  }
}
