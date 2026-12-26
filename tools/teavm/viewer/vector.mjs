// Isolated SVG image. Only numbers, generated IDs and internal operator names
// are serialized. Neither font strings nor input SVG are copied into the image.
const rgb = c => '#' + (c&0xffffff).toString(16).padStart(6,'0')
const matrix = m => 'matrix('+[m.a,m.b,m.c,m.d,m.e,m.f].join(' ')+')'
const limit = () => { throw new Error('COLR vector expansion limit') }

function trim(stops,apex,growing) {
  const valid=stops.filter(([t])=>growing?t>=apex:t<=apex)
  if (valid.some(([t])=>t===apex)) return valid
  if (!valid.length) return [[apex,growing?stops.at(-1)[1]:stops[0][1]]]
  const i=stops.findIndex(([t])=>t>apex)
  const [l,a]=stops[i-1], [r,b]=stops[i]
  const f=(apex-l)/(r-l), wa=(1-f)*(a>>>24), wb=f*(b>>>24)
  let color=Math.round(wa+wb)<<24
  if (wa+wb) for (const shift of [16,8,0]) {
    color|=Math.round((wa*((a>>>shift)&255)+wb*((b>>>shift)&255))/(wa+wb))<<shift
  }
  if (growing) valid.unshift([apex,color])
  else valid.push([apex,color])
  return valid
}

class Vector {
  constructor(left,top,width,height) {
    this.bounds = 'x="'+left+'" y="'+top+'" width="'+width+'" height="'+height+'"'
    this.corners = [[left,top],[left+width,top],[left,top+height],[left+width,top+height]]
    this.defs = []
    this.remaining = 1000000
  }

  define(tag,attrs,content) {
    const id = 'p'+this.defs.length
    const text = '<'+tag+' id="'+id+'" '+attrs+'>'+content+'</'+tag+'>'
    if ((this.remaining-=text.length)<0) limit()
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
    return '<g clip-path="url(#'+id+')">'+child(this)+'</g>'
  }

  gradient(kind,values,stops,extend,m) {
    stops.sort((a,b)=>a[0]-b[0])
    if (stops.length===1) return this.solid(stops[0][1])
    if (kind===8) return this.sweep(values,stops,extend,m)
    const [x,y,a,b,c,d]=values
    const start=stops[0][0], span=stops.at(-1)[0]-start
    if (!span && extend) return ''
    let tag,attrs
    if (kind===4) {
      const dx=c-x,dy=d-y, det=(a-x)*dy-(b-y)*dx
      if (!det) return ''
      const k=det/(dx*dx+dy*dy)
      const x1=x+dy*k*start, y1=y-dx*k*start
      tag='linearGradient'
      attrs='x1="'+x1+'" y1="'+y1+'" x2="'+(x1+dy*k*(span||1))+'" y2="'+(y1-dx*k*(span||1))+'"'
    } else {
      const dx=b-x, dy=c-y, dr=d-a
      if (!dx && !dy && !dr) return ''
      // SVG 2 uses the same moving pair of circles. Preserve their order:
      // reversing a non-nested pair picks the other intersection of the cone.
      let from=start, to=start+span
      if (!span) {
        if (dr<0) from--
        else to++
      }
      const minRadius=Math.min(a+from*dr,a+to*dr)
      if (minRadius<0) {
        if (extend) {
          // A whole repeat (two for reflect) preserves the color phase.
          const period=span*(extend===2?2:1)
          const shift=Math.sign(dr)*period*Math.ceil(-minRadius/(Math.abs(dr)*period))
          from+=shift
          to+=shift
        } else {
          // Trim the invisible negative-radius part and interpolate at the apex.
          const apex=-a/dr
          stops=trim(stops,apex,dr>0)
          from=stops[0][0]
          to=stops.at(-1)[0]
          if (from===to) {
            if (dr<0) from--
            else to++
          }
        }
      }
      tag='radialGradient'
      attrs='fx="'+(x+from*dx)+'" fy="'+(y+from*dy)+'" fr="'+Math.max(0,a+dr*from)+
        '" cx="'+(x+to*dx)+'" cy="'+(y+to*dy)+'" r="'+Math.max(0,a+dr*to)+'"'
    }
    const spread=['pad','repeat','reflect'][extend]
    attrs+=' gradientUnits="userSpaceOnUse" gradientTransform="'+matrix(m)+'" spreadMethod="'+spread+'"'
    const low=stops[0][0], range=stops.at(-1)[0]-low
    const line=stops.map(([t,color])=>[range?(t-low)/range:kind===6 && d<a?1:0,color])
    const stop=(offset,color,alpha)=>'<stop offset="'+offset+'" stop-color="'+rgb(color)+
      '" stop-opacity="'+alpha/255+'"/>'
    const paint=content=>this.rect('url(#'+this.define(tag,attrs,content)+')')
    if (line.every(([,color])=>(color>>>24)===(line[0][1]>>>24)))
      return paint(line.map(([t,color])=>stop(t,color,color>>>24)).join(''))

    // Add two constant-color opacity ramps per interval. Their premultiplied
    // contributions are (1-t)*alpha0*rgb0 and t*alpha1*rgb1.
    const ramps=['','']
    for (let i=1;i<line.length;i++) {
      const [l,lo]=line[i-1], [r,hi]=line[i]
      ramps[0]+=stop(l,lo,lo>>>24)+stop(r,lo,0)
      ramps[1]+=stop(l,hi,0)+stop(r,hi,hi>>>24)
    }
    return this.blend('lighter',paint(ramps[0]),paint(ramps[1]))
  }

  sweep([cx,cy,start,end],stops,extend,m) {
    // FreeType exposes the biased F2DOT14 angles in half-turns. CSS starts
    // at twelve o'clock. The enclosing font matrix already flips the y axis.
    const angles=stops.map(([t,color])=>[(1+start+(end-start)*t)*180,color])
    if (end<start) angles.reverse()
    const first=angles[0][0], last=angles.at(-1)[0]
    if (extend && first===last) return ''
    if (extend===2) angles.push(...angles.slice(0,-1).reverse().map(([t,c])=>[2*last-t,c]))
    const css=(extend?'repeating-':'')+'conic-gradient(from 90deg in srgb,'+
      angles.map(([t,c])=>rgb(c)+(c>>>24).toString(16).padStart(2,'0')+' '+t+'deg').join(',')+')'
    const inv=m.inverse()
    const radius=Math.ceil(Math.max(...this.corners.map(([x,y])=>Math.hypot(
      inv.a*x+inv.c*y+inv.e-cx,inv.b*x+inv.d*y+inv.f-cy))))
    if (!Number.isFinite(radius) || !radius) return ''
    // Use a fixed local viewport to avoid allocating a layout box in font units.
    const transform=m.translate(cx,cy).scale(radius/512).translate(-512,-512)
    return '<foreignObject width="1024" height="1024" transform="'+matrix(transform)+'">'+
      '<div xmlns="http://www.w3.org/1999/xhtml" style="width:100%;height:100%;background:'+css+'"/>'+
      '</foreignObject>'
  }

  composite(mode,backdrop,source) {
    return this.blend(mode,backdrop(this),source(this))
  }

  blend(mode,back,front) {
    if (mode==='clear') return ''
    if (mode==='copy') return front
    if (mode==='dest') return back
    const group=(a,b)=>'<g style="isolation:isolate">'+a+b+'</g>'
    if (mode==='source-over') return group(back,front)
    if (mode==='destination-over') return group(front,back)
    if (mode.endsWith('-in') || mode.endsWith('-out')) {
      const [paint,mask]=mode.startsWith('source')?[front,back]:[back,front]
      const inverse=mode.endsWith('-out')
      // Invert alpha directly. A luminance mask over white introduces
      // engine-dependent color-space conversions at partial coverage.
      let body=mask
      if (inverse) {
        const filter=this.define('filter',this.bounds+' filterUnits="userSpaceOnUse"',
          '<feComponentTransfer><feFuncA type="linear" slope="-1" intercept="1"/></feComponentTransfer>')
        body='<g filter="url(#'+filter+')">'+this.rect('transparent')+mask+'</g>'
      }
      const id=this.define('mask',this.bounds+' maskUnits="userSpaceOnUse" style="mask-type:alpha"',body)
      return '<g mask="url(#'+id+')">'+paint+'</g>'
    }
    if (mode==='xor' || mode.endsWith('-atop')) {
      // The disjoint Porter-Duff contributions add in premultiplied space.
      const ref = body => '<use href="#'+this.define('g','',body)+'"/>'
      const a=ref(back), b=ref(front)
      const dst=this.blend(mode==='destination-atop'?'destination-in':'destination-out',a,b)
      const src=this.blend(mode==='source-atop'?'source-in':'source-out',a,b)
      return this.blend('lighter',dst,src)
    }
    const blend=mode==='lighter'?'plus-lighter':mode
    return group(back,'<g style="mix-blend-mode:'+blend+'">'+front+'</g>')
  }
}

export function vectorImage(draw,left,top,width,height) {
  const v=new Vector(left,top,width,height)
  const content=draw(v)
  if (content.length>v.remaining) limit()
  const svg='<svg xmlns="http://www.w3.org/2000/svg" width="'+width+'" height="'+height+
    '" viewBox="'+[left,top,width,height].join(' ')+'"><defs>'+v.defs.join('')+'</defs>'+content+'</svg>'
  const bytes=new Uint8Array(10+svg.length), view=new DataView(bytes.buffer)
  ;[65534,height,left,top,width].forEach((n,i)=>view.setInt16(2*i,n))
  new TextEncoder().encodeInto(svg,bytes.subarray(10))
  return bytes
}
