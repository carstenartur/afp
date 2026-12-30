// SPDX-License-Identifier: MIT
// Physical fields only. Reading a window never needs embedded fonts, a worker or a rendered page.
import cp500 from './cp500.mjs'
import {fields, payload} from './fields.mjs'
const $ = id => document.getElementById(id)
const panel = $('inspect')
const list = $('field-list')
const status = $('field-summary')
const bytes = $('field-bytes')
const location = $('field-location')
const more = $('field-more')
const kind = $('field-kind')
const filter = $('field-id')
const hex = n => n.toString(16).toUpperCase().padStart(2, '0')
const printable = c => /[\u0000-\u001f\u007f-\u009f]/.test(c) ? '·' : c
const ebcdic = b => printable(cp500[b])
const ascii = b => b < 127 ? printable(String.fromCharCode(b)) : '·'
const follow = $('field-follow'), jump = $('field-jump')
let file, cursor, revision = 0, selection = 0, preview, current, show

function reset() {
  revision++
  selection++
  jump.hidden = true
  jump.onclick = null
  cursor = null
  status.textContent = bytes.textContent = ''
  location.textContent = 'No field selected.'
  list.replaceChildren()
  more.disabled = true
}

export function inspect(source) {
  reset()
  file = source
  panel.open = false
  panel.hidden = !file
  filter.value = ''
  kind.value = 'tags'
  preview = show = null
  current = 0
  follow.checked = false
  follow.disabled = true
  $('field-scan').textContent='Scan from start'
}

export function attachPreview(doc, navigate) {
  preview = doc
  show = navigate
  follow.disabled = !doc
}

export function inspectPage(number) {
  current = number
  if (panel.open && follow.checked) scan(true)
}

function summary(name, data) {
  if (name==='NOP' && Array.from(data.subarray(0,8),ebcdic).join('')==='AIOX2AFP')
    return 'InfoPrint XT signature · '+(data.length>=18 ? Array.from(data.subarray(10,18),ebcdic).join('') : 'short header')
  if (name!=='TLE' && name!=='IEL') return ''
  // Explicitly label the fallback. The Java decoder handles inherited character sets.
  let decode = b => Array.from(b,ebcdic).join(''), encoding='IBM500 preview'
  const lines=[]
  for (let i=0; i<data.length; i+=data[i]) {
    const n=data[i], id=data[i+1]
    if (n<2 || i+n>data.length) return 'Incomplete triplet'
    if (id===1 && n===6) {
      const code=data[i+4]*256+data[i+5]
      if (![500,1208].includes(code)) return 'CCSID '+code+' · use the Java decoder'
      encoding=code===500?'IBM500':'UTF-8'
      decode=code===500 ? b=>Array.from(b,ebcdic).join('') : b=>new TextDecoder().decode(b)
    }
    if ((id===2 || id===54) && n>=4 && lines.length<8) {
      const key=id===54?'Value':data[i+2]===11?'Attribute':'Reference'
      lines.push(key+' ('+encoding+')  '+decode(data.subarray(i+4,i+n)))
    }
  }
  return lines.join('\n')
}

async function reveal(button, entry) {
  const token=++selection
  jump.hidden = true
  for (const other of list.children) other.setAttribute('aria-pressed',String(other===button))
  bytes.textContent=''
  location.textContent=entry.name+' · Byte '+entry.at+' · Flags '+hex(entry.flags)+' · '+entry.scope
  try {
    const body = new Uint8Array(await file.slice(entry.at+9,entry.at+entry.length).arrayBuffer())
    if (token!==selection) return
    let data, title=''
    try {
      data=payload(body,entry.flags)
      title=entry.flags&32?'Segment · continued in next field':summary(entry.name,data)
    } catch (e) { title=e.message+' · raw body'; data=body }
    const lines=title?[title,'']:[]
    lines.push('Offset  Hexadecimal               ASCII      IBM500')
    for (let i=0; i<data.length; i+=8) {
      const row=data.subarray(i,i+8)
      lines.push(hex(i).padStart(6,'0')+'  '+Array.from(row,hex).join(' ').padEnd(23)+'   '+
        Array.from(row,ascii).join('').padEnd(8)+'   '+Array.from(row,ebcdic).join(''))
    }
    if (!data.length) lines.push('Empty payload')
    bytes.textContent=lines.join('\n')
    bytes.scrollTop=bytes.scrollLeft=0
    // A structural counter alone cannot prove a field belongs to a rendered page.
    if (preview && !follow.checked && entry.page && entry.page<=preview.pageCount) {
      const {start,length} = await preview.pageRange(entry.page)
      if (token!==selection || entry.at<start || entry.at+entry.length>start+length) return
      jump.textContent='Show page '+entry.page
      jump.onclick=()=>{ if (token===selection) show(entry.page) }
      jump.hidden=false
    }
  } catch { if (token===selection) bytes.textContent='Cannot read local file.' }
}

async function* pageFields(source, doc, number, running) {
  const {start,length} = await doc.pageRange(number)
  if (!running()) return
  if (!Number.isInteger(start) || !Number.isInteger(length) || start<0 || length<18 || start+length>source.size)
    throw Error('Invalid preview range')
  for await (const entry of fields(source.slice(start,start+length), running, false))
    yield {...entry, at:start+entry.at, page:number, scope:'Page '+number}
}

async function scan(restart) {
  if (restart) reset()
  if (!file || !panel.open) return
  const token=revision
  const prefix=filter.value.trim().toUpperCase()
  if (!/^[0-9A-F]{0,6}$/.test(prefix)) { status.textContent='Use a hexadecimal field ID.'; return }
  const linked=follow.checked && preview && current
  if (!cursor) cursor=linked ? pageFields(file,preview,current,()=>revision===token)
                            : fields(file,()=>revision===token,false)
  const stream=cursor, match=kind.value
  more.disabled=true
  selection++
  jump.hidden=true
  bytes.textContent=''
  location.textContent='Select a record to inspect its data.'
  list.replaceChildren()
  list.scrollTop=0
  status.textContent='Scanning…'
  let count=0, last=0
  try {
    while (count<60 && revision===token) {
      const {value:e,done}=await stream.next()
      if (revision!==token) return
      if (done) {
        status.textContent=count+' matches in this batch · End of '+(linked?'page '+linked:'file')+'.'
        return
      }
      last=e.number
      if (!(last%2048)) {
        status.textContent='Scanned '+last+' fields…'
        await new Promise(resolve=>setTimeout(resolve,0))
        if (revision!==token) return
      }
      if (!e.id.startsWith(prefix) || !(match==='all' || match===e.name ||
          match==='tags' && ['NOP','TLE','IEL','BDI','EDI','LLE'].includes(e.name))) continue
      const button=document.createElement('button')
      button.type='button'
      button.setAttribute('aria-pressed','false')
      button.textContent=e.name+' · '+e.id+' · '+e.length+' B'
      const sub=document.createElement('small')
      sub.textContent=e.scope+' · Byte '+e.at
      button.append(sub)
      button.onclick=()=>reveal(button,e)
      list.append(button)
      count++
    }
    if (revision===token) {
      status.textContent=count+' matches in this batch · Scanned '+last+' fields.'
      more.disabled=false
    }
  } catch (error) {
    if (token===revision) status.textContent=error.message+' · Scan stopped.'
  }
}

panel.ontoggle=()=>panel.open ? scan(true) : reset()
follow.onchange=()=>{
  if (follow.checked) { kind.value='all'; filter.value='' }
  $('field-scan').textContent = follow.checked ? 'Scan page' : 'Scan from start'
  scan(true)
}
$('field-scan').onclick=()=>scan(true)
more.onclick=()=>scan(false)
kind.onchange=()=>scan(true)
filter.oninput=()=>{ reset(); kind.value='all' }
filter.onkeydown=event=>{ if (event.key==='Enter') scan(true) }
