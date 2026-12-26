// Isolated SVG image. Only numbers, generated IDs and internal operator names
// are serialized. Neither font strings nor input SVG are copied into the image.
const rgb = c => '#' + (c&0xffffff).toString(16).padStart(6,'0')
const matrix = m => 'matrix('+[m.a,m.b,m.c,m.d,m.e,m.f].join(' ')+')'
const fallback = Symbol('raster')

class Vector {
  constructor(left,top,width,height) {
    this.bounds = 'x="'+left+'" y="'+top+'" width="'+width+'" height="'+height+'"'
    this.corners = [[left,top],[left+width,top],[left,top+height],[left+width,top+height]]
    this.defs = []
    this.remaining = 1000000
    this.sweeps = 0
    this.reusedPairs = 0
  }

  define(tag,attrs,content) {
    const id = 'p'+this.defs.length
    const text = '<'+tag+' id="'+id+'" '+attrs+'>'+content+'</'+tag+'>'
    if ((this.remaining-=text.length)<0) throw fallback
    this.defs.push(text)
    return id
  }

  rect(fill) {
    return '<rect '+this.bounds+' fill="'+fill+'"/>'
  }

  solid(c) {
    return '<rect '+this.bounds+' fill="'+rgb(c)+'" fill-opacity="'+(c>>>24)/255+'"/>'
  }

  clip(commands,child) {
    const id = this.define('clipPath','','<path d="'+commands.join(' ')+'"/>')
    return '<g clip-path="url(#'+id+')">'+child+'</g>'
  }

  gradient(kind,values,stops,extend,m,sample) {
    if (kind===8) return this.sweep(values,stops,m,sample)
    // SVG interpolates straight components. The COLR sampler interpolates
    // premultiplied components, so use it when opacity varies.
    if (stops.some(([t,c])=>t<0 || t>1 || (c>>>24)!==(stops[0][1]>>>24))) throw fallback
    if (extend && (stops[0][0]!==0 || stops.at(-1)[0]!==1)) throw fallback
    const [x,y,a,b,c,d]=values
    let tag,attrs
    if (kind===4) {
      const dx=c-x,dy=d-y, k=((a-x)*dy-(b-y)*dx)/(dx*dx+dy*dy)
      tag='linearGradient'
      attrs='x1="'+x+'" y1="'+y+'" x2="'+(x+dy*k)+'" y2="'+(y-dx*k)+'"'
    } else {
      if (a<0 || d<=a || Math.hypot(x-b,y-c)>d-a) throw fallback
      tag='radialGradient'
      attrs='fx="'+x+'" fy="'+y+'" fr="'+a+'" cx="'+b+'" cy="'+c+'" r="'+d+'"'
    }
    const spread=['pad','repeat','reflect'][extend]
    if (!spread) throw fallback
    attrs+=' gradientUnits="userSpaceOnUse" gradientTransform="'+matrix(m)+'" spreadMethod="'+spread+'"'
    const content=stops.map(([t,color])=>'<stop offset="'+t+'" stop-color="'+rgb(color)+
      '" stop-opacity="'+(color>>>24)/255+'"/>').join('')
    return this.rect('url(#'+this.define(tag,attrs,content)+')')
  }

  // SVG has no conic gradient primitive. Overlap opaque sectors slightly to
  // avoid hairline seams when a viewer antialiases adjacent paths separately.
  sweep([cx,cy],stops,m,sample) {
    if (++this.sweeps>4 || stops.some(([,c])=>(c>>>24)!==255)) throw fallback
    const inv=m.inverse()
    const r=2*Math.max(...this.corners.map(([x,y])=>Math.hypot(
      inv.a*x+inv.c*y+inv.e-cx,inv.b*x+inv.d*y+inv.f-cy)))
    if (!Number.isFinite(r)) throw fallback
    const step=Math.PI/360, rgba=new Uint8ClampedArray(4)
    const point=t=>[cx+r*Math.cos(t),cy+r*Math.sin(t)].join(' ')
    const paths=[]
    for (let i=0;i<720;i++) {
      const t=i*step
      sample(cx+Math.cos(t+step/2),cy+Math.sin(t+step/2),rgba,0)
      paths.push('<path fill="'+rgb((rgba[0]<<16)|(rgba[1]<<8)|rgba[2])+'" d="M'+cx+' '+cy+
        'L'+point(t)+' '+point(t+step*1.1)+'Z"/>')
    }
    const base=this.rect(rgb((rgba[0]<<16)|(rgba[1]<<8)|rgba[2]))
    return base+'<g shape-rendering="crispEdges" transform="'+matrix(m)+'">'+paths.join('')+'</g>'
  }

  composite(mode,back,front) {
    if (mode==='clear') return ''
    if (mode==='copy') return front
    if (mode==='dest') return back
    const group=(a,b)=>'<g style="isolation:isolate">'+a+b+'</g>'
    if (mode==='source-over') return group(back,front)
    if (mode==='destination-over') return group(front,back)
    if (mode.endsWith('-in') || mode.endsWith('-out')) {
      const [paint,mask]=mode.startsWith('source')?[front,back]:[back,front]
      const inverse=mode.endsWith('-out')
      const body=inverse?this.rect('white')+'<g style="filter:brightness(0)">'+mask+'</g>':mask
      const id=this.define('mask',this.bounds+' maskUnits="userSpaceOnUse" style="mask-type:'+
        (inverse?'luminance':'alpha')+'"',body)
      return '<g mask="url(#'+id+')">'+paint+'</g>'
    }
    if (mode==='xor' || mode.endsWith('-atop')) {
      // The disjoint Porter-Duff contributions add in premultiplied space.
      // Reusing both operands can multiply the expanded tree at every level.
      if (++this.reusedPairs>4) throw fallback
      const ref = body => '<use href="#'+this.define('g','',body)+'"/>'
      const a=ref(back), b=ref(front)
      const dst=this.composite(mode==='destination-atop'?'destination-in':'destination-out',a,b)
      const src=this.composite(mode==='source-atop'?'source-in':'source-out',a,b)
      return this.composite('lighter',dst,src)
    }
    const blend=mode==='lighter'?'plus-lighter':mode
    return group(back,'<g style="mix-blend-mode:'+blend+'">'+front+'</g>')
  }
}

export function vectorImage(draw,left,top,width,height) {
  const v=new Vector(left,top,width,height)
  try {
    const content=draw(v)
    if (content.length>v.remaining) return null
    const svg='<svg xmlns="http://www.w3.org/2000/svg" width="'+width+'" height="'+height+
      '" viewBox="'+[left,top,width,height].join(' ')+'"><defs>'+v.defs.join('')+'</defs>'+content+'</svg>'
    const bytes=new Uint8Array(10+svg.length), view=new DataView(bytes.buffer)
    ;[65534,height,left,top,width].forEach((n,i)=>view.setInt16(2*i,n))
    new TextEncoder().encodeInto(svg,bytes.subarray(10))
    return bytes
  } catch (error) {
    if (error!==fallback) throw error
    return null
  }
}
