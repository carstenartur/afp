import {openDocument, renderPage} from './preview.mjs'
import cp500 from './cp500.mjs'

// A conservative preview policy. Never export fonts or accept bitmap-only embedding.
function checkFont(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const type = view.getUint32(0)
  if (type !== 0x10000 && type !== 0x4f54544f) throw new Error('Expected TrueType or OpenType')
  const count = view.getUint16(4)
  let rights
  for (let i = 0; i < count; ++i) {
    const p = 12 + i * 16
    if (view.getUint32(p) !== 0x4f532f32) continue
    const start = view.getUint32(p + 8)
    const length = view.getUint32(p + 12)
    if (length < 10 || start + length > bytes.length || rights !== undefined) throw new Error('Invalid OS/2 table')
    rights = view.getUint16(start + 8)
  }
  if (rights === undefined || ![0, 4, 8].includes(rights & ~0x100))
    throw new Error('Font embedding permissions unavailable or restricted')
}

async function open(file) {
  if (!(file instanceof Blob) || file.size > 0x7fffffff) throw new Error('Expected a file smaller than 2 GiB')
  const reader = new FileReaderSync()
  const ctx = new OffscreenCanvas(1, 1).getContext('2d')
  const fonts = []
  const count = openDocument(
    (start, length) => new Uint8Array(reader.readAsArrayBuffer(file.slice(start, start + length))),
    (alias, bytes) => {
      checkFont(bytes)
      fonts.push({alias, bytes})
    },
    (alias, size, text) => {
      ctx.font = size + 'px ' + alias
      return ctx.measureText(text).width
    })
  for (const {alias, bytes} of fonts) self.fonts.add(await new FontFace(alias, bytes).load())
  self.postMessage({count, fonts}, fonts.map(font => font.bytes.buffer))
}

self.onmessage = async ({data}) => {
  try {
    if (data.file) await open(data.file)
    else self.postMessage({id: data.id, svg: renderPage(data.number, cp500)})
  } catch (error) {
    self.postMessage({id: data.id, error: error.message || 'Invalid AFP document'})
  }
}
