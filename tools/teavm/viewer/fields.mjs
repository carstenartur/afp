// SPDX-License-Identifier: MIT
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
const hex = n => n.toString(16).toUpperCase().padStart(2, '0')
// Share the framed scan between the inspector and the optional outline worker.
// Body views borrow the read-ahead window. Keep offsets, never cache those views.
export async function* fields(source, running, withBody = true) {
  let base = -1, window, page = 0, doc = 0, group = 0, number = 0, current = 0, active = 0
  const groups = []
  for (let at=0; at<source.size && running();) {
    if (!window || at+9 > base+window.length) {
      base = at
      window = new Uint8Array(await source.slice(at, at+262144).arrayBuffer())
      if (!running()) return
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
    let body
    if (withBody) {
      body = p+length <= window.length
        ? window.subarray(p+9, p+length)
        : new Uint8Array(await source.slice(at+9, at+length).arrayBuffer())
      if (!running()) return
      if (body.length !== length-9) throw Error('Incomplete field at byte '+at)
    }
    yield {id, name, at, length, flags:window[p+6], number:++number, body, page:current,
      scope:[active && 'Document '+active,groups.length && 'Group '+groups.join('.'),
        current && 'Page '+current].filter(Boolean).join(' · ') || 'File'}
    if (name==='EPG') current=0
    if (name==='ENG') groups.pop()
    if (name==='EDT') { active=current=0; groups.length=0 }
    at+=length
  }
}

export function payload(data, flags) {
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
