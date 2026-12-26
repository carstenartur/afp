// Expose only generated SVG primitives. No source XML, CSS or document-provided URLs.
function pageElement(svg, prefix) {
  const root = new DOMParser().parseFromString(svg, 'image/svg+xml').documentElement
  if (root.localName !== 'svg') throw new Error('Invalid preview output')
  for (const node of root.querySelectorAll('*')) {
    if (!['line', 'text', 'image', 'g'].includes(node.localName)) throw new Error('Unexpected page element')
    if (node.localName === 'image' && !node.getAttribute('href')?.startsWith('data:image/png;base64,'))
      throw new Error('Expected inline PNG')
    const family = node.getAttribute('font-family')
    if (node.localName === 'text') node.style.whiteSpace = 'pre'
    if (family?.startsWith('AFPEmbedded')) node.setAttribute('font-family', family.split(',').map(name => prefix + name).join(','))
  }
  return document.importNode(root, true)
}

/** Index a Blob without uploading it. Keep the handle alive while displaying its pages. */
export function openAfp(file, {signal} = {}) {
  return new Promise((resolve, reject) => {
    const worker = new Worker(new URL('./worker.mjs', import.meta.url), {type:'module'})
    const prefix = 'afp' + crypto.randomUUID().replaceAll('-', '')
    const faces = []
    const pending = new Map()
    let serial = 0, closed = false
    function close(error = new DOMException('Preview closed', 'AbortError')) {
      if (closed) return
      closed = true
      signal?.removeEventListener('abort', abort)
      worker.terminate()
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
      if (data.id) {
        const request = pending.get(data.id)
        pending.delete(data.id)
        try {
          if (data.error) throw new Error(data.error)
          request.resolve(pageElement(data.svg, prefix))
        } catch (error) { request.reject(error) }
        return
      }
      try {
        if (data.error) throw new Error(data.error)
        for (const {alias, bytes} of data.fonts) {
          const face = await new FontFace(prefix + alias, bytes).load()
          if (closed) return
          faces.push(face)
          document.fonts.add(face)
        }
        resolve({
          pageCount: data.count,
          close: abort,
          page(number) {
            if (closed) return Promise.reject(new Error('Preview closed'))
            if (!Number.isInteger(number) || number < 1 || number > data.count)
              return Promise.reject(new RangeError('Page out of range'))
            return new Promise((resolvePage, rejectPage) => {
              const id = ++serial
              pending.set(id, {resolve:resolvePage, reject:rejectPage})
              worker.postMessage({id, number})
            })
          }
        })
      } catch (error) { close(error) }
    }
    try { worker.postMessage({file}) } catch (error) { close(error) }
  })
}
