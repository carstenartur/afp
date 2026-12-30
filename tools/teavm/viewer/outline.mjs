// SPDX-License-Identifier: MIT
import {showFinding} from './validator.mjs'

const $ = id => document.getElementById(id)
const toggle = $('contents-toggle'), panel = $('contents'), list = $('contents-list')
const search = $('contents-search'), labels = $('contents-labels'), filtered = $('contents-problems')
const status = $('contents-status'), info = $('contents-info'), position = $('contents-position')
const back = $('contents-back'), next = $('contents-next'), here = $('contents-here')
const profile = $('nop-profile'), removeProfile = $('nop-clear')

function element(name, text, css) {
  const item = document.createElement(name)
  item.textContent = text
  if (css) item.className = css
  return item
}

export function contents(jump, selectPdf) {
  let file, worker, count, page = 0, issues = [], delay, view
  const send = data => worker?.postMessage(data)

  function clear() {
    clearTimeout(delay)
    worker?.terminate()
    worker = view = null
    list.replaceChildren()
    search.value = ''
    filtered.checked = false
    filtered.disabled = back.disabled = next.disabled = here.disabled = search.disabled = true
    status.textContent = info.textContent = position.textContent = ''
  }

  function close() {
    clear()
    profile.value = ''
    $('nop-heading').textContent = 'Private NOP profile'
    removeProfile.hidden = true
    $('nop-options').open = false
    labels.checked = false
    panel.hidden = true
    toggle.setAttribute('aria-expanded', 'false')
    $('reading').classList.remove('split')
  }

  function row(entry, enabled) {
    const item = element('li', '')
    item.dataset.index = entry.i
    item.style.setProperty('--level', Math.min(5, entry.level))
    const branch = entry.kind !== 'page'
    if (branch) {
      item.className = 'branch'
      if (enabled && entry.first <= page && page <= entry.last) item.classList.add('active')
    }
    if (entry.open !== null) {
      const expand = element('button', entry.open ? '−' : '+', 'fold')
      expand.setAttribute('aria-expanded', String(entry.open))
      expand.setAttribute('aria-label', (entry.open ? 'Collapse ' : 'Expand ') + entry.name)
      expand.onclick = () => send({toggle:entry.i})
      item.append(expand)
    }
    const link = element('button', '', 'destination')
    if (entry.path) link.append(element('small', entry.path))
    const range = entry.first === entry.last ? 'p. '+entry.first : 'pp. '+entry.first+'–'+entry.last
    const caption = branch ? entry.name+' · '+(entry.first ? range : 'empty') : entry.name
    link.append(element('span', caption))
    if (entry.title) link.append(element('bdi', entry.title))
    for (const tag of entry.tags) link.append(element('small', tag))
    if (!branch && entry.first === page && enabled) link.setAttribute('aria-current', 'page')
    link.disabled = !enabled || !entry.first
    link.onclick = () => {
      jump(entry.first)
      if (matchMedia('(max-width: 46rem)').matches) {
        document.querySelector('main').scrollIntoView({block:'start'})
      }
    }
    item.append(link)
    if (branch && enabled && entry.first) {
      const pdf = element('button','PDF','choose-pdf')
      pdf.title = 'Export '+entry.name+' as PDF'
      pdf.setAttribute('aria-label',pdf.title)
      pdf.onclick = () => selectPdf({index:entry.i, first:entry.first, last:entry.last, name:entry.name})
      item.append(pdf)
    }
    if (entry.badge) {
      const {issue, errors, warnings} = entry.badge
      const mark = element('button', String(errors+warnings), errors ? 'error' : 'warning')
      mark.title = entry.name+' · '+errors+' errors · '+warnings+' warnings · Show first finding'
      mark.setAttribute('aria-label', mark.title)
      mark.onclick = () => showFinding(issue)
      item.append(mark)
    }
    return item
  }

  function display(data) {
    view = data
    const enabled = !!count && count === data.pageCount
    const focused = document.activeElement
    const focusIndex = focused.closest('#contents-list li')?.dataset.index
    const focusClass = focused.className
    const oldScroll = list.scrollTop
    list.replaceChildren(...data.rows.map(entry => row(entry, enabled)))
    back.disabled = data.start === 0
    next.disabled = data.start + data.rows.length >= data.total
    here.disabled = !enabled || !page
    search.disabled = false
    filtered.checked = data.problemsOnly
    filtered.disabled = !data.hasFindings
    status.textContent = data.total
      ? (data.start+1)+'–'+(data.start+data.rows.length)+' of '+data.total
      : data.pageCount ? 'No matching entries' : 'No entries'
    position.textContent = enabled ? data.location : ''
    const notes = [...data.notices]
    if (count === 0) notes.push('Preview unavailable. Page links are disabled.')
    else if (count && !enabled) notes.push('Page counts differ. Page links are disabled.')
    info.textContent = notes.join(' ')
    list.scrollTop = oldScroll
    if (focusIndex !== undefined) {
      const same = list.querySelector('[data-index="'+focusIndex+'"]')
      const target = same?.getElementsByClassName(focusClass)[0] || same?.querySelector('.destination')
      target?.focus({preventScroll:true})
    }
    if (data.locate) {
      const current = list.querySelector('[aria-current=page]')
      if (current) {
        const {top, bottom} = current.getBoundingClientRect()
        const bounds = list.getBoundingClientRect()
        if (top < bounds.top || bottom > bounds.bottom) list.scrollTop += top - bounds.top - 10
      }
    }
  }

  function open() {
    clear()
    if (!file) return
    panel.hidden = false
    toggle.setAttribute('aria-expanded', 'true')
    $('reading').classList.add('split')
    status.textContent = 'Reading structure…'
    const failed = message => {
      clear()
      status.textContent = message
    }
    try {
      const active = new Worker(new URL('./outline-worker.mjs', import.meta.url), {type:'module'})
      worker = active
      active.onerror = active.onmessageerror = () => {
        if (worker === active) failed('Could not read the contents.')
      }
      active.onmessage = ({data}) => {
        if (worker !== active) return
        if (data.error) failed(data.error)
        else if (data.progress !== undefined) {
          status.textContent = 'Reading structure… '+Math.floor(100*data.progress/file.size)+'%'
        } else display(data)
      }
      const config = profile.files[0]
      $('nop-heading').textContent = config ? 'Private NOP profile · selected' : 'Private NOP profile'
      removeProfile.hidden = !config
      send({file, labels:labels.checked, profileFile:config, page, issues})
    } catch { failed('Could not start the contents worker.') }
  }

  function filter() {
    clearTimeout(delay)
    list.scrollTop = 0
    send({search:search.value, problemsOnly:filtered.checked})
  }

  toggle.onclick = () => {
    if (panel.hidden) {
      open()
      $('contents-heading').focus()
    } else close()
  }
  $('contents-close').onclick = () => { close(); toggle.focus() }
  labels.onchange = open
  profile.onchange = open
  removeProfile.onclick = () => { profile.value=''; open(); profile.focus() }
  search.oninput = () => {
    clearTimeout(delay)
    delay = setTimeout(filter, 120)
  }
  filtered.onchange = filter
  here.onclick = () => {
    search.value = ''
    filtered.checked = false
    clearTimeout(delay)
    send({search:'', problemsOnly:false, locate:true})
  }
  back.onclick = () => { list.scrollTop = 0; send({shift:-1}) }
  next.onclick = () => { list.scrollTop = 0; send({shift:1}) }

  return {
    openExample() { if (panel.hidden) open() },
    // Export independent of the visible filters. Do not send private profiles or decoded labels.
    bookmarks(scope,signal) {
      return new Promise((resolve,reject) => {
        signal.throwIfAborted()
        const scan = new Worker(new URL('./outline-worker.mjs', import.meta.url), {type:'module'})
        function finish(data) {
          signal.removeEventListener('abort',cancel)
          scan.terminate()
          if (data.bookmarks) resolve(data.bookmarks)
          else reject(Error(data.error || 'Could not build PDF bookmarks.'))
        }
        const cancel = () => finish({})
        signal.addEventListener('abort',cancel,{once:true})
        scan.onerror = scan.onmessageerror = cancel
        scan.onmessage = ({data}) => finish(data)
        try { scan.postMessage({file, exportScope:{...scope,count}}) }
        catch { cancel() }
      })
    },
    source(source) {
      close()
      file = source
      count = undefined
      page = 0
      issues = []
      toggle.hidden = !source
    },
    ready(pageCount) {
      count = pageCount
      if (view) display(view)
    },
    select(number) {
      page = number
      send({page})
    },
    findings(items) {
      issues = items.map(({offset, severity}) => ({offset, severity}))
      send({issues})
    }
  }
}
