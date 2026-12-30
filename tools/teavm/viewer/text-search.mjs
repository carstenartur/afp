// SPDX-License-Identifier: MIT
const batch = 50
const clean = s => s.normalize('NFC').replaceAll('\u00ad', '')
  .replace(/[\s\p{Cc}\p{Bidi_Control}]+/gu, ' ').trim()
const fold = s => s.toUpperCase().replaceAll('ẞ', 'SS')

// Keep the original spelling in the snippet. An uppercase expansion such as
// ß → SS changes both the position and the width of a hit in the search copy.
export function matchText(raw, query) {
  const needle = fold(clean(query))
  if (!needle) return null
  const text = clean(raw), upper = fold(text)
  const at = upper.indexOf(needle)
  if (at < 0) return null
  let first = at, last = at + needle.length
  if (text.length !== upper.length) {
    let n = 0
    last = 0
    for (const char of text) {
      if (n <= at) first = last
      n += fold(char).length
      last += char.length
      if (n >= at + needle.length) break
    }
  }
  let left = Math.max(0, first - 40), right = Math.min(text.length, last + 40)
  if (left && /[\uDC00-\uDFFF]/.test(text[left])) left--
  if (/[\uDC00-\uDFFF]/.test(text[right])) right++
  return [(left ? '…' : '') + text.slice(left, first), text.slice(first, last),
          text.slice(last, right) + (right < text.length ? '…' : '')]
}

export function textSearch(jump) {
  const $ = id => document.getElementById(id)
  const panel = $('text-search'), query = $('text-query'), summary = $('text-summary')
  const run = $('text-run'), stop = $('text-stop'), results = $('text-results')
  const back = $('text-back'), next = $('text-next'), pages = $('text-pages')
  let doc, current, job, view = 0

  function clear() {
    job = null
    view++
    run.disabled = false
    stop.hidden = pages.hidden = true
    results.replaceChildren()
    summary.textContent = $('text-range').textContent = ''
  }

  function progress() {
    const {checked, failed, start, hits, running} = job
    const state = running ? 'Searching… · ' : checked < doc.pageCount ? 'Stopped · ' : ''
    const matches = hits.length === 0 ? 'No matches' : hits.length + (hits.length === 1 ? ' matching page' : ' matching pages')
    summary.textContent = state + checked + ' of ' + doc.pageCount + ' pages checked · ' + matches +
      (failed ? ' · ' + failed + ' skipped' : '')
    run.disabled = running
    stop.hidden = !running
    pages.hidden = hits.length <= batch
    back.disabled = start === 0
    next.disabled = start + batch >= hits.length
    if (!pages.hidden) $('text-range').textContent = (start + 1) + '–' + Math.min(hits.length, start + batch)
  }

  function row(page) {
    const button = document.createElement('button'), title = document.createElement('strong')
    button.type = 'button'
    button.dataset.page = page
    if (page === current) button.setAttribute('aria-current', 'page')
    title.textContent = 'Page ' + page
    button.append(title)
    button.onclick = async () => {
      await jump(page)
      if (button.isConnected && page === current && matchMedia('(max-width: 46rem)').matches)
        document.querySelector('main').scrollIntoView({block:'start'})
    }
    results.append(button)
    return button
  }

  function snippet(button, parts) {
    const excerpt = document.createElement('bdi'), mark = document.createElement('mark')
    mark.textContent = parts[1]
    excerpt.append(parts[0], mark, parts[2])
    button.append(excerpt)
  }

  // Retain only page numbers across batches. Re-read the visible excerpts
  // sequentially so a page turn can still reach the document worker.
  async function move(delta) {
    const token = ++view
    job.start += delta
    results.replaceChildren()
    results.scrollTop = 0
    const rows = job.hits.slice(job.start, job.start + batch).map(row)
    progress()
    for (const button of rows) {
      let text
      try { text = await doc.text(Number(button.dataset.page)) }
      catch { text = '' }
      if (token !== view || !panel.open) return
      const parts = matchText(text, job.term)
      if (parts) snippet(button, parts)
      else button.append('Preview unavailable')
    }
  }

  $('text-form').onsubmit = async event => {
    event.preventDefault()
    clear()
    if (!doc || !panel.open) return
    const term = clean(query.value)
    if (!term) { summary.textContent = 'Enter a word or phrase.'; return }
    const task = job = {term, hits:[], checked:0, failed:0, start:0, running:true}
    progress()
    let last = performance.now()
    for (let page = 1; page <= doc.pageCount; page++) {
      let text
      try { text = await doc.text(page) }
      catch { task.failed++ }
      if (task !== job || !task.running || !panel.open) return
      task.checked = page
      const hit = text && matchText(text, term)
      if (hit) {
        task.hits.push(page)
        if (task.hits.length <= task.start + batch) snippet(row(page), hit)
      }
      if (performance.now() - last >= 300) {
        progress()
        last = performance.now()
      }
    }
    task.running = false
    progress()
  }

  stop.onclick = () => {
    if (!job) return
    view++
    job.running = false
    progress()
  }
  back.onclick = () => move(-batch)
  next.onclick = () => move(batch)
  query.oninput = clear
  panel.ontoggle = () => {
    if (!panel.open) { clear(); query.value = '' }
  }

  return {
    source(handle) {
      clear()
      doc = handle
      current = 0
      panel.hidden = !doc
      panel.open = false
      query.value = ''
    },
    select(page) {
      current = page
      results.querySelector('[aria-current]')?.removeAttribute('aria-current')
      results.querySelector('[data-page="' + page + '"]')?.setAttribute('aria-current', 'page')
    }
  }
}
