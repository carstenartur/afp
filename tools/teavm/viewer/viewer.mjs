const input = document.querySelector('input')
const cancel = document.querySelector('button')
const status = document.querySelector('output')
const pages = document.querySelector('main')
let active
function stop(message, clear = true) {
  active?.terminate()
  active = undefined
  cancel.disabled = true
  if (clear) {
    for (const page of pages.children) URL.revokeObjectURL(page.src)
    pages.replaceChildren()
  }
  status.textContent = message
}
cancel.onclick = () => stop('Cancelled')
input.onchange = async () => {
  const file = input.files[0]
  if (!file) return
  input.value = ''
  stop('Reading document…')
  if (file.size > 16 * 1024 * 1024) return stop('File exceeds 16 MiB')
  const worker = new Worker(new URL('./worker.mjs', import.meta.url), {type:'module'})
  active = worker
  cancel.disabled = false
  worker.onerror = () => {
    if (active === worker) stop('Cannot run the preview worker')
  }
  worker.onmessage = ({data}) => {
    if (active !== worker) return
    if (data.error) return stop(data.error)
    if (data.pages) return stop('Pages rendered: ' + data.pages, false)
    const page = new Image()
    page.alt = 'Page ' + (pages.childElementCount + 1)
    page.src = URL.createObjectURL(new Blob([data.svg], {type:'image/svg+xml'}))
    pages.append(page)
  }
  try {
    const bytes = await file.arrayBuffer()
    if (active === worker) worker.postMessage(bytes, [bytes])
  } catch {
    if (active === worker) stop('Cannot read this file')
  }
}
