import {openAfp} from './index.mjs'

const input = document.querySelector('#document')
const status = document.querySelector('output')
const pages = document.querySelector('main')
const nav = document.querySelector('form')
const number = document.querySelector('[type=number]')
const previous = document.querySelector('#previous')
const next = document.querySelector('#next')
const cancel = document.querySelector('#cancel')
let controller, handle, current

function stop(message) {
  controller?.abort()
  controller = handle = undefined
  pages.replaceChildren()
  nav.hidden = true
  cancel.disabled = true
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
  stop('Indexing document…')
  const active = controller = new AbortController()
  cancel.disabled = false
  try {
    const single = document.querySelector('#single').value.trim()
    const double = document.querySelector('#double').value.trim()
    const mixedFonts = single || double ? [{singleByte:Number(single), doubleByte:Number(double)}] : []
    const doc = await openAfp(file, {sharedPhotos:true, signal:active.signal, resources, mixedFonts,
      gocaNormalWidthPt:Number(document.querySelector('#gocaWidth').value.replace(',', '.'))})
    if (active.signal.aborted) return
    handle = doc
    number.max = doc.pageCount
    nav.hidden = false
    await show(1)
  } catch (error) {
    if (controller === active) stop(error.message)
  }
}
