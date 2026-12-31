// SPDX-License-Identifier: MIT
import {fields} from './fields.mjs'

// MO:DCA AFPC-0004-10, figs. 24, 27 and 28. Only copy self-contained
// objects. In particular there is no file resource group, media state,
// dropped group encoding, index, FQN target or external object reference.
const allowed = new Set(('BDT EDT BNG ENG BPG EPG NOP TLE BAG EAG PGD PTD BPT EPT PTX '+
  'BIM EIM IPD BOG EOG OBD OBP MIO IDD BBC EBC BDD BDA MBC BGR EGR GDD GAD MGO').split(' '))

function localTag(body) {
  for (let p=0; p<body.length; p+=body[p]) {
    const n=body[p], type=body[p+1]
    if (n<2 || n>body.length-p) return false
    if (type===2 ? n<5 || body[p+2]!==11 : ![1,0x36,0x80].includes(type)) return false
  }
  return true
}

// Retain offsets only. A second scan through the Java validator checks
// field semantics on both the original and the resulting file before download.
export async function extractAfp(file, page, group, active=()=>true) {
  if (!Number.isInteger(page) || page<1) throw Error('Invalid page number.')
  let doc, outer, chosen, count=0, encodedDepth=0
  const domains=[]
  for await (const f of fields(file,active)) {
    const {at,length,name,body}=f
    const end=at+length
    function fail() { throw Error('Unsupported '+name+' at byte '+at+'. Check this job with the Java tools.') }
    if (f.number>4000000 || !allowed.has(name) || f.flags || length>32768) fail()
    if (f.number%8192===0) await new Promise(resolve=>setTimeout(resolve,0))
    if (name==='TLE' && !localTag(body)) fail()
    if (name==='BDT') {
      if (doc || body.length!==10) fail()
      doc={at,end}
    }
    if (!doc) fail()
    if (f.id.startsWith('D3A8')) {
      if (domains.length>=128) fail()
      if (name!=='BDT' && body.length>8) {
        // Keep a coded character set triplet only with the complete outer group.
        // Track the outermost override until the corresponding ENG, not its first child.
        if (name!=='BNG' || body.length!==14 || body[8]!==6 || body[9]!==1) fail()
        if (!encodedDepth) encodedDepth=domains.length+1
      }
      domains.push(name)
    } else if (f.id.startsWith('D3A9')) {
      if (domains.pop()!=='B'+name.slice(1) || body.length>8) fail()
      if (name==='ENG' && domains.length<encodedDepth) encodedDepth=0
    }
    if (name==='BNG' && !outer) outer={at,first:count+1,depth:domains.length}
    if (name==='BPG') count++
    if (name==='BPG' && count===page) {
      if (group && !outer) throw Error('This page has no outer group.')
      if (!group && encodedDepth)
        throw Error('This page uses an inherited group encoding. Download the outer group instead.')
      chosen={doc, at, part:group ? outer : {at,first:page,last:page}}
    }
    if (name==='EPG' && chosen && count===page) {
      chosen.end=end
      if (!group) chosen.part.end=end
    }
    if (name==='ENG' && domains.length<outer.depth) {
      outer.end=end
      outer.last=count
      outer=null
    }
    if (name==='EDT') {
      doc.close=at
      doc.stop=end
      doc=null
    }
  }
  if (!active()) throw new DOMException('Closed','AbortError')
  if (domains.length || doc || outer) throw Error('Incomplete document.')
  if (!chosen?.end || !chosen.part.end) throw Error('Missing page.')
  const {doc:d,part}=chosen
  const blob=new Blob([file.slice(d.at,d.end),file.slice(part.at,part.end),file.slice(d.close,d.stop)],
    {type:'application/octet-stream'})
  return {blob,first:part.first,last:part.last,start:chosen.at,length:chosen.end-chosen.at,count}
}

function validate(file,signal) {
  signal.throwIfAborted()
  return new Promise((resolve,reject)=>{
    const worker=new Worker(new URL('./worker.mjs',import.meta.url),{type:'module'})
    function finish(error) {
      worker.terminate()
      signal.removeEventListener('abort',cancel)
      if (error) reject(error)
      else resolve()
    }
    const cancel=()=>finish(signal.reason)
    signal.addEventListener('abort',cancel,{once:true})
    worker.onerror=worker.onmessageerror=()=>finish(Error('Could not validate AFP.'))
    worker.onmessage=({data})=>{
      if (data.position!==undefined) return
      try {
        const report=JSON.parse(data.report)
        finish(report.valid ? null : Error('AFP check failed. Review the validation report.'))
      } catch { finish(Error('Could not validate AFP.')) }
    }
    try { worker.postMessage({validate:file}) }
    catch (error) { finish(error) }
  })
}

export function nativeExport() {
  const panel=document.querySelector('#afp-export')
  const result=document.querySelector('#afp-status')
  const buttons=panel.querySelectorAll('button')
  return (file,doc,signal,number,external)=>{
    panel.open=false
    panel.hidden=!file
    result.textContent=''
    for (const button of buttons) {
      button.disabled=false
      button.onclick=!file ? null : async ()=>{
        const page=number()
        for (const b of buttons) b.disabled=true
        result.textContent='Checking page '+page+' and document boundaries…'
        try {
          if (external) throw Error('Use the Java tools to resolve external resources.')
          const part=await extractAfp(file,page,button.id==='afp-group',()=>!signal.aborted)
          const range=await doc.pageRange(page)
          if (part.count!==doc.pageCount || part.start!==range.start || part.length!==range.length)
            throw Error('Page range differs from preview.')
          await validate(file,signal)
          await validate(part.blob,signal)
          if (signal.aborted) return
          const a=document.createElement('a')
          a.href=URL.createObjectURL(part.blob)
          a.download='pages-'+part.first+'-'+part.last+'.afp'
          a.click()
          setTimeout(()=>URL.revokeObjectURL(a.href),60000)
          result.textContent='AFP created from pages '+part.first+'–'+part.last+'.'
        } catch (error) {
          if (!signal.aborted) result.textContent=error.message
        } finally {
          if (!signal.aborted) for (const b of buttons) b.disabled=false
        }
      }
    }
  }
}
