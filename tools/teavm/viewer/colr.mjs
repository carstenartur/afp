import {vectorImage} from './vector.mjs'

// FreeType paint numbers and order. The source and backdrop of every composite
// are isolated so destination operators cannot erase earlier page content.
const modes = ['clear','copy','dest','source-over','destination-over','source-in','destination-in',
  'source-out','destination-out','source-atop','destination-atop','xor','lighter','screen','overlay',
  'darken','lighten','color-dodge','color-burn','hard-light','soft-light','difference','exclusion',
  'multiply','hue','saturation','color','luminosity']

function requireValue(ok) {
  if (!ok) throw new Error('Invalid or oversized COLR paint')
}

function gradient(kind, values, stops, extend) {
  const [x0,y0,u,v,w,z] = values
  const first = stops[0][0], last = stops.at(-1)[0], span = last-first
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

// A stack of solid PaintGlyph nodes is equivalent to ordered SVG paths.
// Keep these as vectors even if the font stores them in a version 1 graph.
export function solidLayers(words) {
  if (words[4]===-1) return words
  const layers = words[4]===1 ? words[5] : 1
  let p = words[4]===1 ? 6 : 4
  const output = Array.from(words.subarray(0,4))
  output.push(-1)
  for (let i=0;i<layers;i++) {
    if (words[p++]!==10) return null
    const start = p
    while (p<words.length && words[p]!==0) {
      const op = words[p++]
      if (op<1 || op>4) return null
      p+=2*Math.max(1,op-1)
    }
    const end = ++p
    if (words[p++]!==2 || p>=words.length) return null
    output.push(words[p++])
    for (let j=start;j<end;j++) output.push(words[j])
  }
  return p===words.length ? Int32Array.from(output) : null
}

export function compose(words, pixels, charge) {
  let index = 4, leaves = 0
  const take = () => {
    requireValue(index<words.length)
    return words[index++]
  }
  const fixed = () => take()/65536
  const scale = pixels/words[1]
  const root = new DOMMatrix([scale,0,0,-scale,scale*words[2],scale*words[3]])
  let minX=Infinity,minY=Infinity,maxX=-Infinity,maxY=-Infinity

  function parse(matrix) {
    const kind = take()
    if (kind===1) {
      const layers = Array.from({length:take()},()=>parse(matrix))
      return ctx => {
        if (ctx.defs) return layers.map(layer=>layer(ctx)).join('')
        for (const layer of layers) layer(ctx)
      }
    }
    if (kind===2 || kind===4 || kind===6 || kind===8) leaves++
    if (kind===2) {
      const c = take()
      return ctx => {
        if (ctx.defs) return ctx.solid(c)
        ctx.fillStyle = 'rgba('+[(c>>>16)&255,(c>>>8)&255,c&255,(c>>>24)/255].join(',')+')'
        ctx.fillRect(0,0,width,height)
      }
    }
    if (kind===4 || kind===6 || kind===8) {
      const values = Array.from({length:kind===8?4:6},fixed)
      const extend = take(), stops = Array.from({length:take()},()=>[fixed(),take()])
      const sample = gradient(kind,values,stops,extend)
      return ctx => {
        if (ctx.defs) return ctx.gradient(kind,values,stops,extend,matrix,sample)
        const tmp = surface()
        const inv = matrix.inverse()
        const image = new ImageData(width,height)
        for (let j=0,p=0;j<height;j++) for (let i=0;i<width;i++,p+=4) {
          const x = left+i+0.5, y = top+j+0.5
          sample(inv.a*x+inv.c*y+inv.e,inv.b*x+inv.d*y+inv.f,image.data,p)
        }
        tmp.putImageData(image,0,0)
        ctx.drawImage(tmp.canvas,0,0)
      }
    }
    if (kind===10) {
      const path = new Path2D(), commands=[]
      for (let op=take();op;op=take()) {
        requireValue(op>=1 && op<=4)
        const coords = []
        for (let i=0;i<Math.max(1,op-1);i++) {
          const x=take(),y=take(), px=matrix.a*x+matrix.c*y+matrix.e,py=matrix.b*x+matrix.d*y+matrix.f
          minX=Math.min(minX,px)
          maxX=Math.max(maxX,px)
          minY=Math.min(minY,py)
          maxY=Math.max(maxY,py)
          coords.push(px,py)
        }
        commands.push(' MLQC'[op],...coords)
        path[['','moveTo','lineTo','quadraticCurveTo','bezierCurveTo'][op]](...coords)
      }
      const child = parse(matrix)
      return ctx => {
        if (ctx.defs) return ctx.clip(commands,child(ctx))
        ctx.save()
        ctx.translate(-left,-top)
        ctx.clip(path)
        ctx.resetTransform()
        child(ctx)
        ctx.restore()
      }
    }
    if (kind===11) return parse(matrix)
    if (kind===12) return parse(matrix.multiply(new DOMMatrix(Array.from({length:6},fixed))))
    if (kind===14) return parse(matrix.translate(fixed(),fixed()))
    if (kind===16 || kind===24 || kind===28) {
      const a=fixed(), b=kind===24?0:fixed(), x=fixed(), y=fixed()
      let next=matrix.translate(x,y)
      if (kind===16) next=next.scale(a,b)
      if (kind===24) next=next.rotate(a*180)
      if (kind===28) next=next.multiply(new DOMMatrix([1,Math.tan(b*Math.PI),-Math.tan(a*Math.PI),1,0,0]))
      return parse(next.translate(-x,-y))
    }
    requireValue(kind===32)
    const mode=modes[take()], backdrop=parse(matrix), source=parse(matrix)
    requireValue(mode)
    return ctx => {
      if (ctx.defs) return ctx.composite(mode,backdrop(ctx),source(ctx))
      if (mode==='clear') return
      const dst=surface()
      backdrop(dst)
      if (mode!=='dest') {
        const src=surface()
        source(src)
        dst.globalCompositeOperation=mode
        dst.drawImage(src.canvas,0,0)
      }
      ctx.drawImage(dst.canvas,0,0)
    }
  }

  const draw=parse(root)
  const left=Math.floor(minX), top=Math.floor(minY)
  const width=Math.ceil(maxX)-left, height=Math.ceil(maxY)-top
  requireValue(index===words.length && width>0 && height>0 && width<=4096 && height<=4096
    && Math.abs(left)<32768 && Math.abs(top)<32768)
  let work=0
  function surface() {
    requireValue((work+=width*height)<=8000000)
    return new OffscreenCanvas(width,height).getContext('2d')
  }
  charge(width*height,leaves)
  const vector=vectorImage(draw,left,top,width,height)
  if (vector) return vector
  const ctx=surface()
  draw(ctx)
  const rgba=ctx.getImageData(0,0,width,height).data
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
