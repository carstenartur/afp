import {compose, solidLayers} from './colr.mjs'

// Memory-only WASI reactor. No filesystem, network or process capabilities.
export async function engine(axes, palette, retry) {
  const response = await fetch(new URL('./fonts.wasm', import.meta.url))
  if (!response.ok) throw new Error('Missing font engine')
  const deny = () => 8 // WASI EBADF
  const stop = () => { throw new Error('Font engine stopped') }
  const {instance} = await WebAssembly.instantiate(await response.arrayBuffer(), {
    wasi_snapshot_preview1: {fd_close:deny, fd_fdstat_get:deny, fd_fdstat_set_flags:deny,
      fd_prestat_get:deny, fd_prestat_dir_name:deny, fd_read:deny, fd_seek:deny,
      fd_write:deny, path_open:deny, proc_exit:stop}
  })
  const ft = instance.exports
  ft._initialize()
  const sources = new Map()
  let current, portable, work, failed = false, remaining = 4000000, vectorBytes = 12000000
  function copy(bytes) {
    current = null
    const p = ft.allocate(bytes.length)
    if (!p) throw new Error('Font memory limit')
    new Uint8Array(ft.memory.buffer, p, bytes.length).set(bytes)
  }

  // The GLC object identifier refers to the original container, including all TTC members.
  function register(alias, bytes) {
    if (alias) {
      sources.set(alias, bytes)
      return ''
    }
    copy(bytes)
    const p = ft.fingerprint(bytes.length)
    let hash = 0n
    for (const byte of new Uint8Array(ft.memory.buffer, p, 16)) hash = hash*256n + BigInt(byte)
    function component(value) {
      const result = [Number(value & 127n)]
      while (value >>= 7n) result.unshift(128 | Number(value & 127n))
      return result
    }
    const body = [43,18,0,4,1,5,...component(hash),...component(BigInt(bytes.length)),0,0,0]
    return [6,body.length,...body].map(n => n.toString(16).padStart(2,'0')).join('')
  }

  function charge(count,leaves) {
    if (leaves) {
      if ((remaining-=count)<0 || (work-=count*leaves)<0) throw new Error('Color raster budget')
    } else if ((vectorBytes-=count)<0) throw new Error('Color vector budget')
  }

  function paint(alias,id,label,pixels,vertical,done) {
    Promise.resolve(glyph(alias,id,label,pixels,vertical)).then(done,()=>done(null))
  }

  function glyph(alias, id, label, pixels, vertical) {
    if (failed) return null
    try {
      const key = alias + ':' + pixels
      if (current !== key) {
        const bytes = sources.get(alias)
        if (id < 0 && (bytes[0] !== 128 || bytes[1] !== 1)) return null
        copy(bytes)
        if (!ft.loadFace(bytes.length, pixels, palette)) return null
        for (const [name, value] of axes) {
          const tag = Array.from(name).reduce((n,c) => n*256+c.charCodeAt(0),0)
          if (!ft.axis(tag, Math.round(value*65536))) return null
        }
        current = key
      }
      if (label) {
        const p = ft.label()
        new Uint8Array(ft.memory.buffer, p, 129).set(new TextEncoder().encode(label+'\0'))
      }
      const ptr = ft.vector(id,vertical,palette)
      if (!ptr) return null
      const size = new Int32Array(ft.memory.buffer,ptr,1)[0]
      const words = new Int32Array(ft.memory.buffer,ptr,size)
      const layers = solidLayers(words)
      if (layers) {
        const result = new Uint8Array(layers.buffer,layers.byteOffset,layers.byteLength).slice()
        result[0]=result[1]=255
        return result
      }
      if (words[4]!==-2) {
        try { return compose(words,pixels,charge,portable) }
        catch (error) {
          if (error.name!=='InvalidStateError' || !portable) throw error
          // The worker has validated and charged this paint. Safari may
          // disallow reading an OffscreenCanvas in a dedicated worker.
          return retry(words.slice(),pixels)
        }
      }
      const p = ft.render(id, vertical)
      const [width,height,x,y,start,pitch,color] = new Int32Array(ft.memory.buffer,p,7)
      if ((remaining -= width*height) < 0) return null
      const result = new Uint8Array(8+4*width*height)
      const view = new DataView(result.buffer)
      ;[width,height,x,y].forEach((value,i) => view.setInt16(2*i,value))
      const data = new Uint8Array(ft.memory.buffer)
      let dest = 8
      for (let row=0; row<height; row++) {
        let src = start+pitch*row
        for (let col=0; col<width; col++,dest+=4) {
          if (!color) result[dest] = data[src++]
          else {
            const alpha = result[dest] = data[src+3]
            if (alpha) for (let i=0;i<3;i++) result[dest+1+i] = Math.round(data[src+2-i]*255/alpha)
            src+=4
          }
        }
      }
      return result
    } catch (error) { failed = error; return null }
  }
  return {
    register, paint,
    get failure() { return failed && failed.message },
    reset(flatten) {
      portable = flatten
      work = 32000000
      remaining = 4000000
      vectorBytes = 12000000
    }
  }
}
