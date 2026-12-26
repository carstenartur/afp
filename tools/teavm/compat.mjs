import {openAfp} from './index.mjs'

let stage
async function verify() {
  const results = {}
  const native = location.search==='?native'
  const strip = document.createElement('div')
  strip.style.cssText='position:fixed;left:0;top:0;display:flex;background:white;z-index:10'
  if (native) document.body.append(strip)
  for (const kind of ['linear','radial','nested','solid','text','sweep']) {
    stage = kind+' open'
    const handle = await openAfp(await (await fetch(kind+'.afp')).blob())
    try {
      stage = kind+' screen'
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
      stage = kind+' print'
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
        stage = kind+' decode '+img.src.slice(0,20)
        await img.decode()
        stage = kind+' sample '+img.src.slice(0,20)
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
  window.printResults = results
  document.title = 'passed'
}
verify().catch(error=>{document.title='failed '+stage+' '+error.message})
