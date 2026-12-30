// SPDX-License-Identifier: MIT
// Physical fields only. Reading a window never needs embedded fonts, a worker or a rendered page.
import cp500 from './cp500.mjs'
const names = {
  D3A088:'MFC', D3A090:'TLE', D3A288:'MCC', D3A66B:'OBD', D3A67B:'IID', D3A688:'MDD', D3A692:'CDD', D3A69B:'PTD1',
  D3A6AF:'PGD', D3A6BB:'GDD', D3A6C5:'FGD', D3A6EB:'BDD', D3A6FB:'IDD', D3A77B:'IOC', D3A788:'MMC', D3A79B:'CTC',
  D3A7A8:'PEC', D3A7AF:'PMC', D3A85F:'BPS', D3A87B:'BII', D3A892:'BOC', D3A89B:'BPT', D3A8A5:'BPF', D3A8A7:'BDI',
  D3A8A8:'BDT', D3A8AD:'BNG', D3A8AF:'BPG', D3A8BB:'BGR', D3A8C4:'BDG', D3A8C5:'BFG', D3A8C6:'BRG', D3A8C7:'BOG',
  D3A8C9:'BAG', D3A8CC:'BMM', D3A8CD:'BFM', D3A8CE:'BRS', D3A8D9:'BSG', D3A8DF:'BMO', D3A8EB:'BBC', D3A8FB:'BIM',
  D3A95F:'EPS', D3A97B:'EII', D3A992:'EOC', D3A99B:'EPT', D3A9A5:'EPF', D3A9A7:'EDI', D3A9A8:'EDT', D3A9AD:'ENG',
  D3A9AF:'EPG', D3A9BB:'EGR', D3A9C4:'EDG', D3A9C5:'EFG', D3A9C6:'ERG', D3A9C7:'EOG', D3A9C9:'EAG', D3A9CC:'EMM',
  D3A9CD:'EFM', D3A9CE:'ERS', D3A9D9:'ESG', D3A9DF:'EMO', D3A9EB:'EBC', D3A9FB:'EIM', D3AB88:'MMT', D3AB8A:'MCF',
  D3AB92:'MCD', D3AB9B:'MPT', D3ABAF:'MPG', D3ABBB:'MGO', D3ABC3:'MDR', D3ABCC:'IMM', D3ABCD:'MMD', D3ABD8:'MPO',
  D3ABEA:'MSU', D3ABEB:'MBC', D3ABFB:'MIO', D3AC6B:'OBP', D3AC7B:'ICP', D3ACAF:'PGP1', D3ADC3:'PPO', D3AF5F:'IPS',
  D3AFAF:'IPG', D3AFC3:'IOB', D3AFD8:'IPO', D3B15F:'MPS', D3B18A:'MCF1', D3B19B:'PTD', D3B1AF:'PGP', D3B1DF:'MMO',
  D3B288:'PFC', D3B2A7:'IEL', D3B490:'LLE', D3EE7B:'IRD', D3EE92:'OCD', D3EE9B:'PTX', D3EEBB:'GAD', D3EEEB:'BDA',
  D3EEEE:'NOP', D3EEFB:'IPD'
}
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
let file, cursor, revision = 0, selection = 0

function reset() {
  revision++
  selection++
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
}

// Maintain a small read-ahead window and retain offsets for just one screen.
async function* fields(source, token) {
  let base = -1, window, page = 0, doc = 0, group = 0, number = 0, current = 0, active = 0
  const groups = []
  for (let at=0; at<source.size && revision===token;) {
    if (!window || at+9 > base+window.length) {
      base = at
      window = new Uint8Array(await source.slice(at, at+262144).arrayBuffer())
      if (revision !== token) return
    }
    const p = at-base
    if (p+9>window.length || window[p]!==90) throw Error('Invalid header at byte '+at)
    const length = 1+window[p+1]*256+window[p+2]
    if (length<9 || at+length>source.size) throw Error('Invalid length at byte '+at)
    const id = hex(window[p+3])+hex(window[p+4])+hex(window[p+5])
    const name = names[id] || 'Unknown'
    if (name==='BDT') active=++doc
    if (name==='BNG') {
      if (groups.length>=128) throw Error('Group nesting limit at byte '+at)
      groups.push(++group)
    }
    if (name==='BPG') current=++page
    yield {id, name, at, length, flags:window[p+6], number:++number,
      scope:[active && 'Document '+active,groups.length && 'Group '+groups.join('.'),
        current && 'Page '+current].filter(Boolean).join(' · ') || 'File'}
    if (name==='EPG') current=0
    if (name==='ENG') groups.pop()
    if (name==='EDT') { active=current=0; groups.length=0 }
    at+=length
  }
}

function payload(data, flags) {
  const start = flags&128 ? data[0] : 0
  let end = data.length
  if (flags&128 && (!start || start>end)) throw Error('Invalid extension')
  if (flags&8) {
    const n = data[end-1] || data[end-3]*256+data[end-2]
    if (!n || n>end-start || (!data[end-1] && n<3)) throw Error('Invalid padding')
    end-=n
  }
  return data.subarray(start,end)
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
  } catch { if (token===selection) bytes.textContent='Cannot read local file.' }
}

async function scan(restart) {
  if (restart) reset()
  if (!file || !panel.open) return
  const token=revision
  const prefix=filter.value.trim().toUpperCase()
  if (!/^[0-9A-F]{0,6}$/.test(prefix)) { status.textContent='Use a hexadecimal field ID.'; return }
  if (!cursor) cursor=fields(file,token)
  const stream=cursor, match=kind.value
  more.disabled=true
  selection++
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
        status.textContent=count+' matches in this batch · End of file.'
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
$('field-scan').onclick=()=>scan(true)
more.onclick=()=>scan(false)
kind.onchange=()=>scan(true)
filter.oninput=()=>{ reset(); kind.value='all' }
filter.onkeydown=event=>{ if (event.key==='Enter') scan(true) }
