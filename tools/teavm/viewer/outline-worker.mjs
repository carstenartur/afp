// SPDX-License-Identifier: MIT
import {buildOutline, bookmarks} from './outline-model.mjs'

// Retain the index off the UI thread, and send only one screen at a time.
const batch = 60
let model, current = 0, start = 0, query = '', problemsOnly = false, findings = []
const expanded = new Set(), badges = new Map()
let pages, depths, owners, after

function index(nodes) {
  pages = new Int32Array(model.pageCount + 1).fill(-1)
  depths = new Uint8Array(nodes.length)
  owners = new Int32Array(nodes.length)
  after = new Int32Array(nodes.length)
  for (let i = 0; i < nodes.length; i++) {
    const {parent, kind, number} = nodes[i]
    if (kind === 'page') pages[number] = i
    if (parent >= 0) depths[i] = depths[parent] + 1
    owners[i] = kind === 'document' ? i : parent < 0 ? -1 : owners[parent]
    after[i] = i + 1
  }
  for (let i = nodes.length - 1; i >= 0; i--) {
    const {parent} = nodes[i]
    if (parent >= 0) after[parent] = Math.max(after[parent], after[i])
  }
}

// Locate an issue by its physical field, even when scope counters are damaged.
// A problem outside a document stays in the file report.
function annotate() {
  const {nodes} = model
  badges.clear()
  findings.forEach(({offset, severity}, issue) => {
    let lo = 0, hi = nodes.length
    while (lo < hi) {
      const i = (lo + hi) >>> 1
      if (nodes[i].at <= offset) lo = i + 1
      else hi = i
    }
    for (let i = lo - 1; i >= 0; i = nodes[i].parent) {
      if (offset >= nodes[i].end) continue
      if (!badges.has(i)) badges.set(i, {issue, errors:0, warnings:0})
      const b = badges.get(i)
      if (severity === 'ERROR') {
        if (!b.errors++) b.issue = issue
      } else b.warnings++
    }
  })
}

const names = {document:'Document', group:'Group', page:'Page'}
const label = node => names[node.kind]+' '+node.number
function matches(node) {
  if (!query) return true
  // A file page number is unambiguous even if a range label also contains it.
  if (/^\d+$/.test(query) && Number(query) >= 1 && Number(query) <= model.pageCount)
    return node.kind === 'page' && node.number === Number(query)
  if (/^(document|group|page) \d+$/.test(query)) return label(node).toLowerCase() === query
  if (label(node).toLowerCase().includes(query)) return true
  return node.title.toLowerCase().includes(query) || node.tags.some(s => s.toLowerCase().includes(query))
}

function show(locate) {
  const {nodes, pageCount, notices} = model
  const here = pages[current] ?? -1
  const filtered = Boolean(query || problemsOnly)
  if (locate && !filtered && here >= 0) {
    for (let i = nodes[here].parent; i >= 0; i = nodes[i].parent) expanded.add(i)
  }
  const visible = []
  for (let i = 0; i < nodes.length;) {
    if ((!problemsOnly || badges.has(i)) && matches(nodes[i])) visible.push(i)
    i = !filtered && !expanded.has(i) ? after[i] : i + 1
  }
  const target = locate ? visible.indexOf(here) : -1
  if (target >= 0) start = Math.floor(target / batch) * batch
  start = Math.min(Math.max(0, start), Math.max(0, Math.floor((visible.length-1) / batch) * batch))
  const rows = visible.slice(start, start + batch).map(i => {
    const node = nodes[i]
    const path = []
    if (filtered) for (let p = node.parent; p >= 0; p = nodes[p].parent) path.push(label(nodes[p]))
    return {
      ...node, i, name:label(node), level:filtered ? 0 : depths[i], path:path.reverse().join(' › '),
      open: !filtered && after[i] > i+1 ? expanded.has(i) : null,
      badge:badges.get(i)
    }
  })
  let location = ''
  if (here >= 0 && owners[here] >= 0) {
    const doc = nodes[owners[here]]
    location = label(doc)+' · Page '+(current-doc.first+1)+' of '+(doc.last-doc.first+1)
    if (doc.first !== 1 || doc.last !== pageCount) location += ' · File page '+current
  }
  self.postMessage({rows, start, total:visible.length, pageCount, notices, location, locate,
                    hasFindings:badges.size > 0, problemsOnly})
}

self.onmessage = async ({data}) => {
  try {
    if (data.exportScope) {
      const outline = await buildOutline(data.file)
      const {count,index,first,last} = data.exportScope
      const selected = outline.nodes[index]
      if (count !== outline.pageCount || (index !== -1 &&
          (first !== selected?.first || last !== selected?.last)))
        throw Error('Could not verify the selected range.')
      self.postMessage({bookmarks:bookmarks(outline,index)})
      return
    }
    if (data.file) {
      current = data.page
      findings = data.issues
      let profile = null
      if (data.profileFile) {
        if (data.profileFile.size > 65536) throw Error('NOP profile exceeds 64 KiB.')
        try { profile = new TextDecoder('utf-8',{fatal:true}).decode(await data.profileFile.arrayBuffer()) }
        catch { throw Error('Cannot read the UTF-8 NOP profile.') }
      }
      model = await buildOutline(data.file, {
        labels:data.labels, profile, progress:at => self.postMessage({progress:at})
      })
      index(model.nodes)
      annotate()
      const doc = owners[pages[current]] ?? 0
      if (model.nodes.length) expanded.add(doc)
      // Start long documents with the group overview. Locate page expands
      // the active branch on demand, even if it is in a later batch.
      show(model.pageCount <= batch)
      return
    }
    // Page turns and validation can finish while the index is being built.
    if (data.page !== undefined) current = data.page
    if (data.issues) {
      findings = data.issues
      if (model) annotate()
      if (!badges.size) problemsOnly = false
    }
    if (!model) return
    if (data.toggle !== undefined) {
      if (!expanded.delete(data.toggle)) expanded.add(data.toggle)
    }
    if (data.search !== undefined) {
      query = data.search.trim().toLowerCase()
      problemsOnly = data.problemsOnly
      start = 0
    }
    if (data.shift) start += data.shift * batch
    show(data.page !== undefined || data.locate)
  } catch (error) {
    self.postMessage({error:error.message || 'Cannot read document structure.'})
  }
}
