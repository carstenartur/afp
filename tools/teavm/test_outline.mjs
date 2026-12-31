// SPDX-License-Identifier: MIT
// Run after tools/teavm/build.sh to exercise the shipped modules.
import assert from 'node:assert/strict'
import {buildOutline} from '../../target/viewer/outline-model.mjs'

const hex = value => Buffer.from(value.replaceAll(' ', ''), 'hex')
const sf = (id, body='', flags=0) => {
  const data = hex(body), size = data.length + 8
  return Buffer.concat([Buffer.from([90, size >> 8, size & 255]), hex(id), Buffer.from([flags, 0, 0]), data])
}
const doc = sf('d3a8a8', 'c4d6c3e4d4c5d5e30000'), edt = sf('d3a9a8')
const group = sf('d3a8ad', 'c7d9d6e4d7f0f0f1'), eng = sf('d3a9ad')
const page = sf('d3a8af', 'd7c1c7c5f0f0f0f1'), epg = sf('d3a9af')
const tag = sf('d3a090', '05020b00c1 05360000c2')
const note = sf('d3eeee', 'e2c5c3d9c5e3')
const data = (...parts) => new Blob(parts)
const labels = {labels:true}

// Two documents, nested and empty groups. Page numbers never reset at EDT.
const job = data(doc, group, tag, note, page, epg, group, page, epg, eng, eng,
                 group, eng, page, epg, edt, doc, page, epg, edt)
const plain = await buildOutline(job)
assert.equal(plain.pageCount, 4)
assert.deepEqual(plain.nodes.map(n => [n.kind,n.parent,n.number,n.first,n.last]), [
  ['document',-1,1,1,3], ['group',0,1,1,2], ['page',1,1,1,1],
  ['group',1,2,2,2], ['page',3,2,2,2], ['group',0,3,0,0],
  ['page',0,3,3,3], ['document',-1,2,4,4], ['page',7,4,4,4]
])
assert.equal(plain.nodes[2].at, doc.length + group.length + tag.length + note.length)
assert.equal(plain.nodes[2].end, plain.nodes[2].at + page.length + epg.length)
assert.equal(plain.nodes[0].end, plain.nodes[7].at)
assert.equal(plain.nodes[7].end, job.size)
assert.ok(plain.nodes.every(n => !n.title && !n.tags.length))
const named = await buildOutline(job, labels)
assert.equal(named.nodes[0].title, 'DOCUMENT')
assert.deepEqual(named.nodes[1].tags, ['TLE · A = B'])
assert.ok(!JSON.stringify(named).includes('SECRET'))
const extension = await buildOutline(data(doc,sf('d3a8ff'),page,epg,edt))
assert.equal(extension.pageCount, 1)
assert.equal(extension.nodes[1].parent, 0)
assert.ok(extension.notices.length)

// Split a UTF-8 attribute over two fields with extension and padding.
// The next page outside this group uses IBM500 again.
const utf = sf('d3a8ad', '47726f7570202031 0601000004b8')
const first = sf('d3a090', '02ab 05020b0041 06360000c3', 0xa0)
const second = sf('d3a090', 'a4 01', 8)
const mixed = await buildOutline(data(doc,utf,first,second,first,second,eng,page,tag,epg,edt),labels)
assert.equal(mixed.nodes[1].title,'Group  1')
assert.deepEqual(mixed.nodes[1].tags, ['TLE · A = ä','TLE · A = ä'])
assert.deepEqual(mixed.nodes[2].tags, ['TLE · A = B'])
const malformed = await buildOutline(data(doc,group,sf('d3a090','0000'),tag,eng,edt),labels)
assert.deepEqual(malformed.nodes[1].tags, ['TLE · A = B'])
assert.ok(malformed.notices.length)
const brokenPrefix = sf('d3a090','ff',0xa0)
const broken = await buildOutline(data(doc,group,brokenPrefix,tag,eng,edt),labels)
assert.deepEqual(broken.nodes[1].tags, [])
const capped = await buildOutline(data(doc,group,...Array(17).fill(tag),eng,edt),labels)
assert.equal(capped.nodes[1].tags.length,16)
assert.ok(capped.notices.length)
const unknown = sf('d3a8ad','c7d9d6e4d7f0f0f1 06010000ffff')
const fallback = await buildOutline(data(doc,unknown,tag,eng,page,tag,epg,edt),labels)
assert.deepEqual(fallback.nodes[1].tags, [])
assert.deepEqual(fallback.nodes[2].tags, ['TLE · A = B'])

// IEL offsets start at BDT and cannot target a page in the following document.
const bdi = sf('d3a8a7'), edi = sf('d3a9a7')
const index = sf('d3b2a7','0502ca00c1 0c028700d7c1c7c5f0f0f0f1 062d00000013')
const indexed = await buildOutline(data(bdi,index,tag,edi,doc,page,epg,edt,doc,page,epg,edt),labels)
assert.deepEqual(indexed.nodes[1].tags, ['IEL · A','IEL / TLE · A = B'])
assert.deepEqual(indexed.nodes[3].tags, [])
// EDI inherits the encoding of the BDI name, even if IEL uses a different one.
const begin = sf('d3a8a7','496e646578203031 0601000004b8 0601000001f4')
const end = sf('d3a9a7','496e646578203031')
const encoded = await buildOutline(data(begin,index,end,doc,page,epg,edt),labels)
assert.deepEqual(encoded.nodes[1].tags, ['IEL · A'])
const wrongEnd = sf('d3a9a7','496e646578203032')
const mismatch = await buildOutline(data(begin,index,wrongEnd,doc,page,epg,edt),labels)
assert.deepEqual(mismatch.nodes[1].tags, [])
for (const parts of [
  [bdi,index,index], [sf('d3a8a7','c9d5c4c5e7f0f0f1 05028300c4'),index],
  [bdi,sf('d3b2a7','0502ca00c1 062dffffffff')],
  [bdi,sf('d3b2a7','0502ca00c1 062d00000014')],
  [bdi,sf('d3b2a7','0502ca00c1 05020d00c2 062d00000013')],
  [bdi,sf('d3b2a7','0502ca00c1 0a2d0000001300000001')]
]) {
  const bad = await buildOutline(data(...parts,tag,edi,doc,page,epg,edt),labels)
  assert.deepEqual(bad.nodes[1].tags, [])
  assert.ok(bad.notices.length)
}

// No invented boundaries, and resource overlays never label document pages.
const resources = [sf('d3a8c6'),sf('d3a8df'),tag,sf('d3a9df'),sf('d3a9c6')]
assert.deepEqual((await buildOutline(data(...resources,doc,page,epg,edt),labels)).nodes[1].tags, [])
await assert.rejects(buildOutline(data(doc,page,edt)), /Unmatched/)
await assert.rejects(buildOutline(data(doc,page)), /Incomplete/)
await assert.rejects(buildOutline(data(doc,hex('5a0009'),edt)), /header|length/)
await assert.rejects(buildOutline(data(doc,...Array(65).fill(group))), /nesting/)
await assert.rejects(buildOutline(job,{active:()=>false}), {name:'AbortError'})
console.log('AFP outline hierarchy, label provenance, privacy and verified jumps passed')

// Bookmarks are a subtree in output coordinates. Private text is never a title.
const {bookmarks} = await import('../../target/viewer/outline-model.mjs')
const privateProfile = 'name=Mail\nformat=delimited\nsignature=ACME:\nscope=PAGE\ncolumns=id,batch'
const nop1 = sf('d3eeee','41434d453a37',32), nop2 = sf('d3eeee','3132337c303031')
const mail = data(doc,page,epg,group,page,nop1,nop2,epg,group,page,epg,eng,eng,edt,doc,page,epg,edt)
const opts = {profile:privateProfile}
const profiled = await buildOutline(mail,opts)
assert.deepEqual(profiled.nodes[3].tags,['NOP · id = 7123','NOP · batch = 001'])
assert.ok(profiled.nodes.every(n=>!n.title))
assert.ok(!JSON.stringify(await buildOutline(mail,labels)).includes('7123'))
assert.deepEqual(bookmarks(profiled,2), [
  {depth:0,title:'Group 1',page:1},{depth:1,title:'Group 2',page:2}
])
assert.deepEqual(bookmarks(profiled).map(x=>[x.title,x.page]),
  [['Document 1',1],['Group 1',2],['Group 2',3],['Document 2',4]])
assert.deepEqual(bookmarks(named).map(x=>x.title),['Document 1','Group 1','Group 2','Document 2'])
assert.throws(()=>bookmarks(named,5))
const invalidNop = await buildOutline(data(doc,page,nop1,tag,nop2,epg,edt),opts)
assert.ok(invalidNop.notices.length)
assert.deepEqual(invalidNop.nodes[1].tags,[])
console.log('Private profile selection and local PDF destinations passed')

// Native extraction takes a contiguous source slice plus its document boundaries.
// Page 2 sits inside a nested group. The adjacent recipient's NOP must not follow.
const {extractAfp} = await import('../../target/viewer/extract.mjs')
const firstPage = data(page,epg), secondPage = data(page,note,epg)
const envelope = data(group,tag,firstPage,group,secondPage,eng,eng)
const batch = data(doc,group,note,firstPage,eng,envelope,edt)
const bytes = async blob => Buffer.from(await blob.arrayBuffer())
const extracted = await extractAfp(batch,3,true)
assert.deepEqual([extracted.first,extracted.last],[2,3])
assert.deepEqual(await bytes(extracted.blob), await bytes(data(doc,envelope,edt)))
assert.deepEqual(await bytes((await extractAfp(batch,3,false)).blob),await bytes(data(doc,secondPage,edt)))
// A page-local tag inherits the BNG's coded character set even through a nested group.
// Only the intact outer group can retain that context. The next sibling is independent.
const ccpGroup = sf('d3a8ad','c7d9d6e4d7f0f0f1 060100000025')
const aeg = data(sf('d3a8c9'),sf('d3a6af','000009600960000100000100000000'),sf('d3a9c9'))
const inherited = data(ccpGroup,group,page,aeg,tag,epg,eng,page,aeg,epg,eng)
const sibling = data(page,aeg,note,epg)
const withCcp = data(doc,inherited,group,sibling,eng,edt)
for (const n of [1,2]) await assert.rejects(extractAfp(withCcp,n,false),/inherited.*group/)
assert.deepEqual(await bytes((await extractAfp(withCcp,1,true)).blob),await bytes(data(doc,inherited,edt)))
assert.deepEqual(await bytes((await extractAfp(withCcp,3,false)).blob),await bytes(data(doc,sibling,edt)))
const otherGroup = sf('d3a8ad','c7d9d6e4d7f0f0f1 038101')
await assert.rejects(extractAfp(data(doc,otherGroup,firstPage,eng,edt),1,true),/BNG at byte/)
await assert.rejects(extractAfp(data(doc,page,epg,edt),1,true),/outer group/)
await assert.rejects(extractAfp(batch,4,false),/page/)
await assert.rejects(extractAfp(batch,3,true,()=>false),{name:'AbortError'})
for (const part of [bdi,sf('d3a8c6'),sf('d3abcc'),sf('d3af5f'),sf('d3ab8a'),sf('d3eeee','',32),
                    sf('d3a090','05028700c1'),sf('d3ffff')]) {
  await assert.rejects(extractAfp(data(doc,part,firstPage,edt),1,false),/byte/)
}
await assert.rejects(extractAfp(data(doc,group,page,epg,edt),1,false),/byte/)
await assert.rejects(extractAfp(data(doc,firstPage,edt,doc,page),1,false),/Incomplete/)
console.log('Native AFP extraction preserved the outer group and rejected unsupported dependencies')
