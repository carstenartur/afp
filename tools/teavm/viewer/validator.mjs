// SPDX-License-Identifier: MIT
// A report describes physical, zero-based file locations. Only a deliberate
// click reads local bytes for display. The download contains the Java report.
const $ = id => document.getElementById(id)
const panel = $('validation'), run = $('check-run'), stop = $('check-stop'), save = $('check-save')
const status = $('check-summary'), findings = $('findings'), issues = $('issues')
const title = $('check-title'), data = $('check-data'), hint = $('check-hint')
const jump = $('check-jump'), bytes = $('check-bytes')
let file, worker, report, selected, download, notify

function conceal() {
  bytes.hidden = true
  bytes.replaceChildren()
  jump.setAttribute('aria-expanded', 'false')
}

function terminate() {
  worker?.terminate()
  worker = null
  run.disabled = false
  stop.hidden = true
}

function clear() {
  terminate()
  notify?.([])
  if (download) URL.revokeObjectURL(download)
  download = report = selected = null
  save.hidden = findings.hidden = true
  issues.replaceChildren()
  data.replaceChildren()
  status.textContent = title.textContent = hint.textContent = ''
  conceal()
}

// Cross-link by report index without revealing the surrounding bytes.
export function showFinding(index) {
  const button = issues.children[index]
  if (!button) return
  panel.open = true
  button.click()
  button.focus({preventScroll:true})
  findings.scrollIntoView({block:'nearest'})
  button.scrollIntoView({block:'nearest'})
}

export function validationSource(source, onFindings) {
  clear()
  notify = onFindings
  file = source
  panel.open = false
  panel.hidden = !file
}

function detail(label, value) {
  if (value == null || value === '') return
  const key = document.createElement('dt'), description = document.createElement('dd')
  key.textContent = label
  description.textContent = value
  data.append(key, description)
  return description
}

function reference(label) {
  const item = detail('Reference', label)
  // Printed page numbers in AFPC-0004-10 start after 32 PDF pages of front matter.
  const page = /^AFPC-0004-10\b.*?\bpp?\.\s*(\d+)/.exec(label)
  if (!item || !page) return
  const link = document.createElement('a')
  link.textContent = label + ' ↗'
  link.href = 'https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf#page=' + (32 + Number(page[1]))
  link.target = '_blank'
  link.rel = 'noopener noreferrer'
  item.replaceChildren(link)
}

function select(issue, button) {
  conceal()
  selected = issue
  for (const other of issues.children) other.setAttribute('aria-pressed', String(other === button))
  title.textContent = issue.message
  data.replaceChildren()
  detail('Location', [issue.document > 0 && 'Document ' + issue.document,
    issue.page > 0 && 'Page ' + issue.page, issue.path].filter(Boolean).join(' · '))
  detail('Field', [issue.ordinal > 0 && '#' + issue.ordinal, issue.field, issue.id].filter(Boolean).join(' · '))
  detail('Start', 'Byte ' + issue.offset)
  detail('Found', issue.actual)
  detail('Expected', issue.expected)
  reference(issue.reference)
  hint.textContent = issue.hint
  jump.textContent = 'Inspect byte ' + issue.byteOffset
  jump.disabled = !Number.isSafeInteger(issue.byteOffset) || issue.byteOffset < 0 || issue.byteOffset > file.size
}

const hex = (n, width) => n.toString(16).toUpperCase().padStart(width, '0')
panel.ontoggle = () => { if (!panel.open) conceal() }

jump.onclick = async () => {
  if (!bytes.hidden) return conceal()
  const focus = selected, at = focus.byteOffset
  const start = Math.max(0, at - at % 8 - 24)
  jump.setAttribute('aria-expanded', 'true')
  bytes.hidden = false
  bytes.textContent = 'Reading…'
  try {
    const local = new Uint8Array(await file.slice(start, start + 64).arrayBuffer())
    if (selected !== focus || bytes.hidden) return
    const mark = document.createElement('mark')
    bytes.textContent = ''
    for (let i = 0; i < local.length || start + i === at; i++) {
      if (i % 8 === 0) bytes.append((i ? '\n' : '') + hex(start + i, 8) + '  ')
      const value = i < local.length ? hex(local[i], 2) : 'EOF'
      if (start + i === at) {
        mark.textContent = value
        bytes.append(mark)
      } else bytes.append(value)
      bytes.append(' ')
    }
    bytes.focus({preventScroll:true})
    mark.scrollIntoView({block:'nearest', inline:'nearest'})
  } catch {
    if (selected === focus) bytes.textContent = 'Cannot read local bytes.'
  }
}

function show(json) {
  const result = JSON.parse(json)
  const errors = result.issues.filter(issue => issue.severity === 'ERROR').length
  const warnings = result.issues.length - errors
  const count = (n, term) => n + ' ' + term + (n === 1 ? '' : 's')
  const labels = [result.profile, count(result.fields, 'field'), count(errors, 'error'), count(warnings, 'warning')]
  if (!result.complete) labels.push('Incomplete scan')
  if (result.truncated) labels.push('Report limit reached')
  status.textContent = labels.join(' · ')
  for (const issue of result.issues) {
    const button = document.createElement('button')
    button.type = 'button'
    if (issue.severity === 'WARNING') button.className = 'warning'
    const code = document.createElement('strong'), address = document.createElement('small')
    code.textContent = issue.severity + ' · ' + issue.code
    address.textContent = [issue.page > 0 && 'Page ' + issue.page, issue.field, 'Byte ' + issue.byteOffset]
      .filter(Boolean).join(' · ')
    button.append(code, issue.message, address)
    button.onclick = () => select(issue, button)
    issues.append(button)
  }
  findings.hidden = !issues.firstChild
  if (issues.firstChild) select(result.issues[0], issues.firstChild)
  issues.scrollTop = 0
  notify?.(result.issues)
  report = json
  save.hidden = false
}

save.onclick = () => {
  if (!report) return
  if (!download) download = URL.createObjectURL(new Blob([report], {type:'application/json'}))
  const link = document.createElement('a')
  link.href = download
  link.download = 'afp-validation.json'
  link.click()
}

stop.onclick = () => {
  terminate()
  status.textContent = 'Validation stopped.'
}

run.onclick = () => {
  clear()
  if (!file) return
  run.disabled = true
  stop.hidden = false
  status.textContent = 'Checking document…'
  function failed() {
    clear()
    status.textContent = 'Could not validate this document. Check the file and browser support.'
  }
  try {
    const active = new Worker(new URL('./worker.mjs', import.meta.url), {type:'module'})
    worker = active
    active.onerror = active.onmessageerror = () => {
      if (worker === active) failed()
    }
    active.onmessage = ({data}) => {
      if (worker !== active) return
      if (data.position !== undefined) {
        if (file.size) status.textContent = 'Checking document… ' + Math.floor(100 * data.position / file.size) + '%'
        return
      }
      terminate()
      if (data.error) status.textContent = data.error
      else {
        try { show(data.report) }
        catch { failed() }
      }
    }
    active.postMessage({validate:file})
  } catch { failed() }
}
