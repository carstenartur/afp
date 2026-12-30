import {openAfp, openPpml} from './index.mjs'

let stage
function progress(name) {
  stage = name
  console.debug('AFP check '+stage)
}
async function checkIcc(native) {
  progress('ICC grid')
  const {createCmykTransform} = await import('./icc.mjs')
  const profile = await (await fetch('synthetic.icc')).blob()
  const transform = await createCmykTransform(profile)
  const input = new Uint8Array(await (await fetch('grid.cmyk')).arrayBuffer())
  const expected = new Uint8Array(await (await fetch('grid.rgb')).arrayBuffer())
  if (input.length !== 83521*4 || expected.length !== 83521*3) throw Error('Incomplete grid')
  let sum = 0, max = 0
  for (let i=0; i<input.length; i+=65536) {
    const actual = transform(input.subarray(i,i+65536))
    for (let j=0; j<actual.length; j++) {
      const delta = Math.abs(expected[3*i/4+j]-actual[j])
      sum += delta
      max = Math.max(max,delta)
    }
  }
  const mean = sum/expected.length
  if (mean >= 0.1 || max > 3) throw Error(JSON.stringify({mean,max}))
  progress('ICC worker')
  const doc = await openAfp(await fixture('icc'), {cmykProfile:profile})
  try {
    const url = (await doc.page(1)).querySelector('image').href.baseVal
    const index = 3*(4+17*(8+17*(2+17*6)))
    const rgb = [...expected.slice(index,index+3)]
    window.iccResult = {mean,max,rgb,runtime:doc.runtime}
    if (native) {
      window.iccPng = url
    } else {
      const img = new Image()
      img.src = url
      await img.decode()
      const ctx = document.createElement('canvas').getContext('2d')
      ctx.drawImage(img,0,0)
      const pixel = [...ctx.getImageData(10,10,1,1).data]
      if (pixel[3]!==255 || rgb.some((v,i)=>Math.abs(pixel[i]-v)>3))
        throw Error(JSON.stringify({pixel,rgb}))
      window.iccResult.pixel = pixel
    }
  } finally { doc.close() }
}

async function fixture(name) {
  const response = await fetch(name+'.afp')
  if (!response.ok) throw Error('Missing fixture '+name+' (HTTP '+response.status+')')
  return response.blob()
}

async function verify() {
  const results = {}
  const native = location.search==='?native'
  const strip = document.createElement('div')
  strip.style.cssText='position:fixed;left:0;top:0;display:flex;background:white;z-index:10'
  if (native) document.body.append(strip)
  for (const kind of ['linear','radial','nested','solid','text','sweep']) {
    progress(kind+' open')
    const handle = await openAfp(await fixture(kind))
    try {
      progress(kind+' screen')
      const page = await handle.page(1)
      document.querySelector('main').replaceChildren(page)
      if (kind==='text') {
        try { await handle.printSvg(1) }
        catch (error) {
          if (error.message.includes('requires outlines')) continue
          throw error
        }
        throw new Error('Exported live embedded text')
      }
      progress(kind+' print')
      const xml = await handle.printSvg(1)
      results[kind] = xml
      if (kind==='solid') {
        if (!xml.includes('<path') || xml.includes('<image')) throw new Error(kind)
        continue
      }
      if (!xml.includes('data:image/png;base64,') || xml.includes('data:image/svg')) throw new Error(kind)
      const print = new DOMParser().parseFromString(xml,'image/svg+xml')
      for (const image of [page.querySelector('image'),print.querySelector('image')]) {
        const img = new Image()
        img.src = image.href.baseVal
        progress(kind+' decode '+img.src.slice(0,20))
        await img.decode()
        progress(kind+' sample '+img.src.slice(0,20))
        if (native) {
          img.style.cssText='width:116px;height:204px;flex:none'
          strip.append(img)
          continue
        }
        const ctx = document.createElement('canvas').getContext('2d')
        ctx.drawImage(img,0,0)
        const x = {linear:14,radial:21,nested:5,sweep:5}[kind]
        const rgba = [...ctx.getImageData(x,25,1,1).data]
        const ok = kind==='nested' ? Math.abs(rgba[3]-128)<5 :
          rgba.every((v,i)=>Math.abs(v-[51,0,204,159][i])<12)
        if (!ok) throw new Error(kind+' '+img.src.slice(0,20)+' '+rgba)
      }
    } finally { handle.close() }
  }
  progress('PPML package and document navigation')
  const ppml = await openPpml(await (await fetch('sample.zip')).blob())
  try {
    if (ppml.documents.length !== 2 || ppml.pageInfo(2).documentLabel !== 'B' ||
        (await ppml.page(2)).querySelectorAll('image').length !== 1)
      throw Error('Expected the reused image on the second document')
  } finally { ppml.close() }
  await checkIcc(native)
  window.printResults = results
  document.title = 'passed'
}
verify().catch(error=>{document.title='failed '+stage+' '+error.message})
