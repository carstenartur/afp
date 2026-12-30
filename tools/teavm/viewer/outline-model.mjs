// SPDX-License-Identifier: MIT
// Optional viewer index. Source offsets stay independent of the renderer.
// MO:DCA AFPC-0004-10, pp. 62-65, 76-82, 197-198, 342-343 and 381.
import cp500 from './cp500.mjs'
import {fields, payload} from './fields.mjs'
import {parseNopProfile} from './nop-profile.mjs'

const kinds = {BDT:'document', BNG:'group', BPG:'page'}
const utf8 = new TextDecoder('utf-8', {fatal:true})
const invalid = () => { throw Error('Unsupported metadata') }

function decode(bytes, code) {
  const value = code === 500 ? Array.from(bytes, b => cp500[b]).join('')
    : code === 1208 ? utf8.decode(bytes) : invalid()
  // Do not allow control characters or bidi overrides to disguise labels.
  if (/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(value)) invalid()
  return value.trim()
}

// Apply the declared character set to subsequent strings within this field.
// Preserve the inherited encoding on exit from TLE and IEL.
function metadata(bytes, field, code) {
  const start = field === 'TLE' || field === 'IEL' ? 0 : field === 'BDT' ? 10 : 8
  if (start && bytes.length && bytes.length < 8) invalid()
  let first, name, key, value, target, offset, external = false
  for (let p = start; p < bytes.length;) {
    const n = bytes[p], type = bytes[p+1]
    if (n < 3 || n === 255 || p+n > bytes.length) invalid()
    const content = () => decode(bytes.subarray(p+4, p+n), code)
    if (type === 1) {
      if (n !== 6) invalid()
      code = 256*bytes[p+4] + bytes[p+5]
      first ??= code
    } else if (type === 2) {
      if (n < 5 || bytes[p+3] !== 0) invalid()
      const kind = bytes[p+2]
      if (kind === 0x83 && field === 'BDI') external = true
      if (kind === 0x0b && field === 'TLE') {
        if (key !== undefined) invalid()
        key = content()
      } else if (kind === 0x87 || kind === 0x0d) {
        if (target) invalid()
        target = {kind:kind === 0x87 ? 'page' : 'group', name:content()}
      } else if (kind === (field === 'IEL' ? 0xca : 1)) {
        if (name !== undefined) invalid()
        name = content()
      }
    } else if (type === 0x36 && field === 'TLE') {
      if (n < 4 || value !== undefined) invalid()
      value = content()
    } else if (type === 0x2d && field === 'IEL') {
      if (offset !== undefined || (n !== 6 && n !== 10)) invalid()
      const view = new DataView(bytes.buffer, bytes.byteOffset+p, n)
      offset = view.getUint32(2)
      // The optional high word follows the low word. Such offsets cannot
      // address a viewer input. Four FF bytes mark an external reference.
      if ((n === 10 && view.getUint32(6)) || offset >= 0x80000000) invalid()
    }
    p += n
  }
  if (start && bytes.length >= 8 && !(bytes[0] === 255 && bytes[1] === 255))
    name ??= decode(bytes.subarray(0, 8), first ?? code)
  if (field === 'IEL' && (!name || offset === undefined)) invalid()
  if (field === 'TLE' && (!key || value === undefined)) invalid()
  return {code, nameCode:first ?? code, name:name || '', external, offset, target, key, value}
}

const skipped = 'Some labels used unsupported or incomplete metadata.'
const unresolved = 'Some index targets were external or could not be verified.'
const limited = 'Some labels were omitted to limit memory use.'

// Only a directly observed BPG or BNG in the following document can be
// matched by an IEL. A reference never becomes a seek or a network request.
export async function buildOutline(file, {labels=false, profile=null, active=()=>true, progress=()=>{}}={}) {
  if (file.size >= 0x80000000) throw Error('The outline requires a file smaller than 2 GiB.')
  const nop = profile === null ? null : parseNopProfile(profile)
  const notices = new Set(), nodes = [], stack = [], pending = new Map()
  const counts = {document:0, group:0, page:0}
  const root = {code:500, index:-1}
  let budget = 1048576, base = 0, last, nextProgress = 0
  let segment, buffer, used = 0

  function add(tags, value) {
    if (tags.length >= 16 || value.length > budget) return notices.add(limited)
    budget -= value.length
    tags.push(value)
  }

  function discardIndex() {
    if (pending.size) notices.add(unresolved)
    pending.clear()
    last = null
  }

  function annotate(e, frame) {
    if (e.name === 'IEL') last = null
    if (frame.external) return
    if (segment && used < 0) {
      if (!(e.flags & 32)) segment = null
      return
    }
    let data = payload(e.body, e.flags)
    if (segment || e.flags & 32) {
      buffer ??= new Uint8Array(65527)
      if (!segment) used = 0
      if (used + data.length > buffer.length) invalid()
      buffer.set(data, used)
      used += data.length
      if (e.flags & 32) {
        segment = e.name
        return
      }
      segment = null
      data = buffer.subarray(0, used)
    }
    if (e.name === 'NOP') {
      const scope = {BDT:'DOCUMENT', BNG:'PAGE_GROUP', BPG:'PAGE'}[frame.field]
      if (scope) for (const value of nop(data, scope)) add(nodes[frame.index].tags, 'NOP · '+value)
      return
    }
    const m = metadata(data, e.name, frame.code)
    if (e.name === 'IEL') {
      if (frame.field !== 'BDI' || pending.size >= 16384) return notices.add(unresolved)
      if (pending.has(m.offset)) {
        pending.set(m.offset, null)
        return notices.add(unresolved)
      }
      last = {target:m.target, tags:[]}
      add(last.tags, 'IEL · ' + m.name)
      pending.set(m.offset, last)
    } else if (m.target) {
      // An explicit override may point outside the current node.
      notices.add(unresolved)
    } else if (m.value) {
      const tag = m.key + ' = ' + m.value
      if (frame.field === 'BDI' && last) add(last.tags, 'IEL / TLE · ' + tag)
      else if (frame.field === 'BPG' || frame.field === 'BNG') add(nodes[frame.index].tags, 'TLE · ' + tag)
      else notices.add(unresolved)
    }
  }

  for await (const e of fields(file, active, labels || !!nop)) {
    if (e.number > 4000000) throw Error('Outline field limit reached.')
    if (e.at >= nextProgress) {
      progress(e.at)
      nextProgress = e.at + 4194304
    }
    const outer = stack.at(-1) || root
    const field = e.name
    if (segment && segment !== field) {
      notices.add(skipped)
      segment = null
    }
    // Unknown extensions do not establish, or close, a known scope.
    if (field === 'Unknown') {
      notices.add('Unrecognized fields were skipped.')
      continue
    }
    if (e.id.startsWith('D3A8')) {
      if (stack.length >= 128) throw Error('Outline nesting limit at byte ' + e.at)
      // Keep side resources and private data out of the document hierarchy.
      const hidden = outer.hidden || !(field in kinds || field === 'BPF' || field === 'BDI')
      const frame = {field, hidden, endId:e.id.slice(4), index:-1, code:outer.code}
      stack.push(frame)
      if (hidden) continue
      const top = outer === root || outer.field === 'BPF'
      const inDocument = outer.field === 'BDT' || outer.field === 'BNG'
      const allowed = field === 'BPF' ? outer === root
        : field === 'BPG' || field === 'BNG' ? inDocument : top
      if (!allowed || e.flags & 32)
        throw Error('Unexpected ' + field + ' at byte ' + e.at)
      if (field === 'BNG') {
        frame.depth = (outer.depth || 0) + 1
        if (frame.depth > 64) throw Error('Outline group nesting limit at byte ' + e.at)
      }
      if (field === 'BDI' || field === 'BPF') discardIndex()
      if (field === 'BDT') base = e.at
      let title = ''
      if (labels) {
        try {
          const m = metadata(payload(e.body, e.flags), field, outer.code)
          frame.code = m.code
          title = m.name
          if (field === 'BDI') {
            frame.external = m.external
            frame.name = m.name
            frame.nameCode = m.nameCode
            if (m.external) notices.add(unresolved)
          }
        } catch {
          frame.code = null
          frame.external = field === 'BDI'
          notices.add(skipped)
        }
      }
      const kind = kinds[field]
      if (!kind) continue
      const number = ++counts[kind]
      if (nodes.length >= 200000 || counts.page > 100000) throw Error('Outline entry limit reached.')
      const node = {kind, parent:outer.index, number, first:0, last:0, at:e.at, end:0, title:'', tags:[]}
      if (kind === 'page') node.first = node.last = number
      if (title.length <= budget) {
        node.title = title
        budget -= title.length
      } else notices.add(limited)
      const match = pending.get(e.at-base)
      if (match && kind !== 'document') {
        const ref = match.target
        if (!ref || (ref.kind === kind && title && ref.name === title)) node.tags = match.tags
        else notices.add(unresolved)
        pending.delete(e.at-base)
      }
      frame.index = nodes.push(node)-1
    } else if (e.id.startsWith('D3A9')) {
      if (outer.endId !== e.id.slice(4)) throw Error('Unmatched end field at byte ' + e.at)
      stack.pop()
      if (outer.hidden) continue
      if (field === 'EDT' || field === 'EPF') discardIndex()
      if (field === 'EDI' && labels) {
        try {
          const end = metadata(payload(e.body, e.flags), field, outer.nameCode)
          if (end.name && end.name !== outer.name) discardIndex()
        } catch { discardIndex() }
        last = null
      }
      if (outer.index < 0) continue
      const node = nodes[outer.index]
      node.end = e.at + e.length
      if (node.parent >= 0 && node.first) {
        const parent = nodes[node.parent]
        parent.first ||= node.first
        parent.last = node.last
      }
    } else if (!outer.hidden && ((labels && (field === 'TLE' || field === 'IEL')) ||
                                 (nop && field === 'NOP' && outer.index >= 0))) {
      try { annotate(e, outer) }
      catch {
        // Once a segment fails, never interpret the tail as a new attribute.
        segment = e.flags & 32 ? field : null
        used = -1
        notices.add(field === 'NOP' ? 'Some NOP records could not be decoded.' : skipped)
      }
    }
  }
  if (!active()) throw new DOMException('Outline scan cancelled.', 'AbortError')
  if (stack.length) throw Error('Incomplete structure at byte ' + file.size)
  discardIndex()
  if (segment) notices.add(skipped)
  return {nodes, pageCount:counts.page, notices:[...notices]}
}

// Only structural names go into a recipient's PDF. Use the actual subtree,
// not matching ranges: a document and its only group can cover identical pages.
export function bookmarks({nodes}, index = -1) {
  const root = nodes[index]
  if (index !== -1 && (!root?.first || root.kind === 'page')) throw Error('Invalid PDF selection.')
  const first = root?.first ?? 1, items = [], levels = new Uint8Array(nodes.length)
  for (let i=Math.max(0,index); i<nodes.length; i++) {
    const node=nodes[i]
    if (root && node.at >= root.end) break
    if (!node.first || node.kind==='page') continue
    const depth = levels[i] = i===index || node.parent<0 ? 0 : levels[node.parent]+1
    if (items.length>=100000) throw Error('Too many PDF bookmarks. Select a smaller group.')
    items.push({depth, title:(node.kind==='group'?'Group ':'Document ')+node.number, page:node.first-first+1})
  }
  return items
}
