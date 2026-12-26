function requireValue(ok) {
  if (!ok) throw new Error('Unsupported or oversized portable paint')
}

function gradient(kind, values, stops, extend) {
  stops.sort((a,b)=>a[0]-b[0])
  const [x0,y0,u,v,w,z] = values
  const first = stops[0][0], last = stops.at(-1)[0], span = last-first
  if (!span && extend && stops.length>1) return () => {}
  let position
  if (kind===4) {
    // Project the color line along the p0-p2 axis.
    const dx = w-x0, dy = z-y0, det = (u-x0)*dy-(v-y0)*dx
    requireValue(det!==0)
    position = (x,y) => ((x-x0)*dy-(y-y0)*dx)/det
  } else if (kind===6) {
    const dx = v-x0, dy = w-y0, dr = z-u, a = dx*dx+dy*dy-dr*dr
    position = (x,y) => {
      x-=x0
      y-=y0
      const b = x*dx+y*dy+u*dr, c = x*x+y*y-u*u
      if (a===0) return c/(2*b)
      const d = Math.sqrt(b*b-a*c)
      const t = (b+d)/a, s = (b-d)/a
      return u+dr*Math.max(t,s)>=0 ? Math.max(t,s) : Math.min(t,s)
    }
  } else {
    requireValue(v!==u)
    position = (x,y) => ((Math.atan2(y-y0,x-x0)/Math.PI+2)%2-1-u)/(v-u)
  }
  return (x,y,rgba,p) => {
    let t = position(x,y)
    if (!Number.isFinite(t) || kind===6 && u+t*(z-u)<0) return
    if (extend && span>0) {
      const n = (t-first)/span
      const f = n-Math.floor(n)
      t = first+span*(extend===2 && (Math.floor(n)&1) ? 1-f : f)
    }
    let lo = 0, hi = stops.length
    while (lo<hi) {
      const mid = (lo+hi)>>>1
      if (stops[mid][0]<=t) lo=mid+1
      else hi=mid
    }
    const [l,a] = stops[Math.max(0,lo-1)], [r,b] = stops[Math.min(lo,stops.length-1)]
    const f = l===r ? 0 : (t-l)/(r-l)
    const wa = (a>>>24)*(1-f), wb = (b>>>24)*f
    rgba[p+3] = wa+wb
    for (let i=0;i<3;i++) {
      const shift = 16-8*i
      rgba[p+i] = (((a>>>shift)&255)*wa+((b>>>shift)&255)*wb)/(wa+wb)
    }
  }
}

// Render only the individual color glyph, never the entire page.
export function portableImage(draw,left,top,width,height,charge,leaves) {
  let work=0, stage="allocate"
  function surface() {
    requireValue((work+=width*height)<=8000000)
    const canvas=typeof document==='undefined' ? new OffscreenCanvas(width,height) :
      Object.assign(document.createElement('canvas'),{width,height})
    return canvas.getContext('2d',{willReadFrequently:true})
  }
  charge(width*height,leaves)
  const ctx=surface()
  // Each temporary source is consumed exactly once. Some workers cannot
  // draw an OffscreenCanvas directly but can import its ImageBitmap.
  function blit(target,source) {
    try { target.drawImage(source.canvas,0,0) }
    catch (error) {
      if (error.name!=='InvalidStateError') throw error
      const bitmap=source.canvas.transferToImageBitmap()
      try { target.drawImage(bitmap,0,0) }
      finally { bitmap.close() }
    }
  }
  function painter(ctx) {
    return {
      solid(c) {
        ctx.fillStyle = 'rgba('+[(c>>>16)&255,(c>>>8)&255,c&255,(c>>>24)/255].join(',')+')'
        ctx.fillRect(0,0,width,height)
      },
      gradient(kind,values,stops,extend,matrix) {
        const sample = gradient(kind,values,stops,extend)
        const tmp = surface(), inv = matrix.inverse()
        const image = tmp.createImageData(width,height)
        for (let j=0,p=0;j<height;j++) for (let i=0;i<width;i++,p+=4) {
          const x = left+i+0.5, y = top+j+0.5
          sample(inv.a*x+inv.c*y+inv.e,inv.b*x+inv.d*y+inv.f,image.data,p)
        }
        stage="gradient upload"
        tmp.putImageData(image,0,0)
        stage="gradient draw"
        blit(ctx,tmp)
      },
      clip(commands,child) {
        stage="clip"
        ctx.save()
        ctx.translate(-left,-top)
        ctx.beginPath()
        for (let i=0;i<commands.length;) {
          const op=commands[i++]
          if (op==='M') ctx.moveTo(commands[i++],commands[i++])
          else if (op==='L') ctx.lineTo(commands[i++],commands[i++])
          else if (op==='Q') ctx.quadraticCurveTo(commands[i++],commands[i++],commands[i++],commands[i++])
          else ctx.bezierCurveTo(commands[i++],commands[i++],commands[i++],commands[i++],commands[i++],commands[i++])
        }
        ctx.clip()
        ctx.setTransform(1,0,0,1,0,0)
        child(this)
        ctx.restore()
      },
      composite(mode,backdrop,source) {
        if (mode==='clear') return
        const dst=surface()
        backdrop(painter(dst))
        if (mode!=='dest') {
          const src=surface()
          source(painter(src))
          dst.globalCompositeOperation=mode
          requireValue(dst.globalCompositeOperation===mode)
          stage="composite source"
          blit(dst,src)
        }
        stage="composite destination"
        blit(ctx,dst)
      }
    }
  }
  let rgba
  try {
    draw(painter(ctx))
    stage="readback"
    rgba=ctx.getImageData(0,0,width,height).data
  } catch (error) {
    if (error.name==='InvalidStateError') throw error
    throw new Error('Portable paint '+stage+' '+error.message)
  }
  const bytes=new Uint8Array(8+rgba.length)
  const view=new DataView(bytes.buffer)
  ;[width,height,left,top].forEach((value,i)=>view.setInt16(i*2,value))
  for (let i=0;i<rgba.length;i+=4) {
    bytes[i+8]=rgba[i+3]
    bytes[i+9]=rgba[i]
    bytes[i+10]=rgba[i+1]
    bytes[i+11]=rgba[i+2]
  }
  return bytes
}
