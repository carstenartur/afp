import {portableImage} from './portable.mjs'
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

// Only 2D transforms are needed. Worker support for DOM geometry varies.
class Affine {
  constructor([a,b,c,d,e,f]) {
    Object.assign(this,{a,b,c,d,e,f})
  }
  multiply(m) {
    const {a,b,c,d,e,f}=this
    return new Affine([a*m.a+c*m.b,b*m.a+d*m.b,a*m.c+c*m.d,b*m.c+d*m.d,
      a*m.e+c*m.f+e,b*m.e+d*m.f+f])
  }
  translate(x,y) { return this.multiply(new Affine([1,0,0,1,x,y])) }
  scale(x,y=x) { return this.multiply(new Affine([x,0,0,y,0,0])) }
  rotate(degrees) {
    const r=degrees*Math.PI/180, x=Math.cos(r), y=Math.sin(r)
    return this.multiply(new Affine([x,y,-y,x,0,0]))
  }
  inverse() {
    const {a,b,c,d,e,f}=this, det=a*d-b*c
    requireValue(det!==0)
    return new Affine([d/det,-b/det,-c/det,a/det,(c*f-d*e)/det,(b*e-a*f)/det])
  }
}

export function compose(words, pixels, charge, portable) {
  let index = 4, expanded = 0, leaves = 0, composite = false
  const take = () => {
    requireValue(index<words.length)
    return words[index++]
  }
  const fixed = () => take()/65536
  const scale = pixels/words[1]
  const root = new Affine([scale,0,0,-scale,scale*words[2],scale*words[3]])
  let minX=Infinity,minY=Infinity,maxX=-Infinity,maxY=-Infinity

  function parse(matrix,weight=1) {
    // Atop and XOR reference each input twice. Bound the expanded tree,
    // allowing unrelated sibling groups to share the same page safely.
    requireValue((expanded+=weight)<=32768)
    const childAt = transform => parse(transform,weight)
    const kind = take()
    if (kind===1) {
      const layers = Array.from({length:take()},()=>childAt(matrix))
      return ctx => layers.map(layer=>layer(ctx)).join('')
    }
    if (kind===2 || kind===4 || kind===6 || kind===8) leaves++
    if (kind===2) {
      const c = take()
      return ctx => ctx.solid(c)
    }
    if (kind===4 || kind===6 || kind===8) {
      const values = Array.from({length:kind===8?4:6},fixed)
      const extend = take(), stops = Array.from({length:take()},()=>[fixed(),take()])
      requireValue(extend>=0 && extend<=2 && stops.length>0 && stops.length<=256)
      return ctx => ctx.gradient(kind,values,stops,extend,matrix)
    }
    if (kind===10) {
      const commands=[]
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
      }
      const child = childAt(matrix)
      return ctx => ctx.clip(commands,child)
    }
    if (kind===11) return childAt(matrix)
    if (kind===12) return childAt(matrix.multiply(new Affine(Array.from({length:6},fixed))))
    if (kind===14) return childAt(matrix.translate(fixed(),fixed()))
    if (kind===16 || kind===24 || kind===28) {
      const a=fixed(), b=kind===24?0:fixed(), x=fixed(), y=fixed()
      let next=matrix.translate(x,y)
      if (kind===16) next=next.scale(a,b)
      if (kind===24) next=next.rotate(a*180)
      if (kind===28) next=next.multiply(new Affine([1,Math.tan(b*Math.PI),-Math.tan(a*Math.PI),1,0,0]))
      return childAt(next.translate(-x,-y))
    }
    requireValue(kind===32)
    composite = true
    const mode=modes[take()]
    requireValue(mode)
    const factor=mode==='xor' || mode.endsWith('-atop') ? 2 : 1
    const backdrop=parse(matrix,weight*factor), source=parse(matrix,weight*factor)
    return ctx => ctx.composite(mode,backdrop,source)
  }

  const draw=parse(root)
  const left=Math.floor(minX), top=Math.floor(minY)
  const width=Math.ceil(maxX)-left, height=Math.ceil(maxY)-top
  requireValue(index===words.length && width>0 && height>0 && width<=4096 && height<=4096
    && Math.abs(left)<32768 && Math.abs(top)<32768)
  if (portable===true || portable==='composites' && composite) return portableImage(draw,left,top,width,height,charge,leaves)
  const vector=vectorImage(draw,left,top,width,height)
  charge(vector.length,0)
  return vector
}
