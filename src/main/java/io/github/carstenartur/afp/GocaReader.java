package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;

/** GOCA absolute GPS windows. Coordinates increase upwards. */
final class GocaReader {
    private final DocumentBudget budget;
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private ObjectAreaDescriptor area;
    private final PageGeometry page;
    private byte[] origin;
    private int mapping=0x20;
    private double pixelWidth,pixelHeight;
    private GraphicsState state;
    private boolean compact;
    private byte[] name;
    private double scale, left, top;

    private final double normalWidth;
    private final GocaDefaults defaults=new GocaDefaults();

    static void checkWidth(double width) {
        if (!Double.isFinite(width) || (width!=0 && (width<.05 || width>3276.75)))
            throw new IllegalArgumentException("Invalid GOCA normal width");
    }

    GocaReader(DocumentBudget budget,double normalWidth,PageGeometry page) {
        this.page=page;
        this.budget=budget;
        this.normalWidth=normalWidth;
    }

    static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Malformed or unsupported GOCA object");
    }

    private static int signed(byte[] bytes, int i) { return (short)u16(bytes,i); }
    private static int u24(byte[] bytes, int i) { return ((bytes[i]&255)<<16) | u16(bytes,i+1); }

    void field(StructuredField field) throws IOException {
        byte[] b = field.body();
        switch (field.identifier()) {
            case 0xd3a8bb -> {
                require(b.length==0 || b.length==8);
                name=b;
            }
            case 0xd3a9bb -> require(b.length==0 || Arrays.equals(name,b));
            case 0xd3a8c7, 0xd3a9c7 -> { }
            case 0xd3a66b -> {
                // Compact OBD/OBP and short RGB orders are used by readAFP's examples.
                compact = b.length==15 && u16(b,0)==0x064b && u16(b,6)==0x094c && b[8]==0;
                area = compact ? new ObjectAreaDescriptor(u16(b,2),u16(b,4),u24(b,9),u24(b,12))
                        : ObjectAreaDescriptor.read(b);
                require(area.xUnits()>0 && area.yUnits()>0 && area.width()>0 && area.height()>0);
            }
            case 0xd3ac6b -> {
                require(compact ? b.length==8 && u16(b,0)==6 : b.length==24);
                origin=b;
            }
            case 0xd3abbb -> {
                require(b.length==5 && u16(b,0)==5 && u16(b,2)==0x0304);
                mapping=b[4]&255;
            }
            case 0xd3a6bb -> window(b);
            case 0xd3eebb -> {
                budget.reserveEncodedBytes(b.length);
                require(data.size()+b.length<=4_000_000);
                data.write(b,0,b.length);
            }
            default -> throw new IOException("Unexpected GOCA field");
        }
    }

    private void window(byte[] b) throws IOException {
        require(state==null && area!=null && origin!=null);
        byte[] window=null;
        boolean subset=false;
        for (int i=0;i<b.length;) {
            require(i+2<=b.length);
            int next=i+2+(b[i+1]&255);
            require(next<=b.length);
            switch (u16(b,i)) {
                case 0xf612 -> {
                    require(window==null);
                    window=Arrays.copyOfRange(b,i,next);
                }
                case 0xf707 -> {
                    require(!subset && Arrays.equals(Arrays.copyOfRange(b,i+2,next),
                            new byte[]{(byte)0xb0,0,0,2,0,1,0}));
                    subset=true;
                }
                default -> {
                    require(b[i]==0x21);
                    defaults.read(b,i,next);
                }
            }
            i=next;
        }
        require(window!=null);
        b=window;
        require((compact ? b[2]==0 : (b[2]&0xe7)==0x40) && b[3]==0 && b[4]==0
                && (b[5]==0 || b[5]==1) && signed(b,6)>0 && u16(b,6)==u16(b,8));
        double base=b[5]==0 ? 720 : 720/2.54;
        scale=base/u16(b,6);
        left=-scale*signed(b,12);
        top=scale*signed(b,18);
        var placement=GocaMapping.resolve(page,area,origin,mapping,
                scale*(signed(b,14)-signed(b,12)),scale*(signed(b,18)-signed(b,16)));
        state=placement.state();
        // Embedded image pels have their own physical resolution, independent of MGO scaling.
        pixelWidth=page.inlineScale();
        pixelHeight=page.baselineScale();
        if ((b[2]&16)!=0) {
            require(signed(b,10)>=0);
            if (signed(b,10)>0) pixelWidth=pixelHeight=base/u16(b,10);
        } else if ((b[2]&8)!=0) {
            pixelWidth=72.0/120;
            pixelHeight=72.0/144;
        }
        pixelWidth/=placement.sx();
        pixelHeight/=placement.sy();
    }

    void finish(List<Mark> marks,GocaText.Decoder decoder) throws IOException {
        byte[] b=data.toByteArray();
        require(state!=null && b.length>0);
        // Compact appended payloads in place. A split can fall inside any order.
        int length=0;
        boolean chained=false,prolog=false;
        for (int i=0; i<b.length;) {
            require(b.length-i>=14 && u16(b,i)==0x700c);
            int flags=b[i+7]&255, append=flags&6, size=u16(b,i+8);
            require(i+14+size<=b.length && (append==0 || append==6 && i>0));
            if (append==0) {
                if (chained) new Drawing(marks,decoder).orders(b,0,length,prolog);
                length=0;
                chained=(flags&128)==0;
                prolog=(flags&16)!=0;
            }
            if (chained) {
                System.arraycopy(b,i+14,b,length,size);
                length+=size;
            }
            i+=14+size;
        }
        if (chained) new Drawing(marks,decoder).orders(b,0,length,prolog);
    }

    private final class Drawing {
        private final List<Mark> output;
        private final List<Segment> path=new ArrayList<>();
        private final double unit=defaults.normal>0 ? defaults.normal : normalWidth==0 ? scale : normalWidth;
        private double x=left,y=top, width=unit*defaults.width;
        private Cap cap=defaults.cap;
        private Join join=defaults.join;
        private int type=defaults.type;
        private List<Double> custom=List.of();
        private GocaColor color=defaults.color;
        private boolean filling, boundary, alternate;
        private final GocaPatterns patterns=new GocaPatterns(scale,budget,defaults.pattern);
        private int symbol=defaults.symbol;
        private double cellWidth=4.2,cellHeight=4.2;
        private int p=defaults.arc[0],q=defaults.arc[1],r=defaults.arc[2],s=defaults.arc[3];

        private final GocaText text=new GocaText(defaults,scale);
        private final GocaText.Decoder decoder;

        Drawing(List<Mark> output,GocaText.Decoder decoder) {
            patterns.origin(left+defaults.referenceX*scale,top-defaults.referenceY*scale);
            this.decoder=decoder;
            this.output=output;
            defaultCell();
        }
        private void defaultCell() {
            if (defaults.cellX==0 || defaults.cellY==0) cellWidth=cellHeight=4.2;
            else { cellWidth=defaults.cellX*scale; cellHeight=defaults.cellY*scale; }
        }
        double x(byte[] b,int i) { return left+scale*signed(b,i); }
        double y(byte[] b,int i) { return top-scale*signed(b,i); }

        private Stroke stroke() {
            if (!custom.isEmpty()) {
                var lengths=new ArrayList<Double>(custom.size());
                for (double multiple : custom) lengths.add(multiple*width);
                return new Stroke(cap,join,lengths);
            }
            return new Stroke(cap,join,switch (type) {
                case 1 -> List.of(0.0,2*width);
                case 2 -> List.of(3*width,3*width);
                case 3 -> List.of(6*width,4*width,0.0,4*width);
                case 4 -> List.of(0.0,3*width,0.0,7*width);
                case 5 -> List.of(8*width,3*width);
                case 6 -> List.of(6*width,3*width,0.0,3*width,0.0,3*width);
                default -> List.of();
            });
        }

        void emit() throws IOException {
            require(path.size()>=2);
            budget.reserveOutlineSegments(path.size()+5+custom.size());
            boolean fill=filling && patterns.visible();
            boolean outline=type!=8 && (!filling || boundary);
            if (outline || fill) {
                var style=fill ? patterns.tile(color) : null;
                var shape=new Path(path,fill?color.argb():null,outline?color.argb():null,
                        width,filling && alternate,stroke(),style,
                        fill && style==null ? color.cmyk() : null,outline ? color.cmyk() : null);
                output.add(new Positioned(shape,state));
            }
            path.clear();
        }

        void orders(byte[] b,int i,int end,boolean prolog) throws IOException {
            while (i<end) {
                if (b[i]==0) { i++; continue; }
                require(end-i>=2);
                require(path.size() < 65536);
                int op=b[i++]&255, n=b[i++]&255;
                if (op==0x3e) { require(prolog && n==0); prolog=false; continue; }
                if (prolog) require(op<0x68 || op==0xa0 || op==0xb2);
                if (op==1) { require(i+n<=end); i+=n; continue; }
                if (!filling && !path.isEmpty() && op!=0x81 && op!=0xa5 && op!=0x85 && op!=0xa1) emit();
                if (op==0xfe) {
                    require(!filling && (n==0xdc || n==0xdd) && i+2<=end);
                    int next=i+2+u16(b,i);
                    require(next<=end);
                    patterns.gradient(b,i+2,next,n==0xdd,left,top,p,q,r,s);
                    i=next;
                    continue;
                }
                if (op>=0x18 && op<=0x1b) {
                    require(!filling);
                    switch (op) {
                        case 0x18 -> { require(n<=8); type=n==0 ? defaults.type : n; custom=List.of(); }
                        case 0x19 -> width=(n==0 ? defaults.width : n)*unit;
                        case 0x1a -> { cap=n==0 ? defaults.cap : GocaDefaults.cap(n); }
                        case 0x1b -> { join=n==0 ? defaults.join : GocaDefaults.join(n); }
                    }
                    continue;
                }
                if (op==8 || op==10 || op==12 || op==13 || op==0x28 || op==0x29 || op==0x3c) {
                    require(!filling);
                    switch (op) {
                        case 8 -> patterns.select(n);
                        case 0x3c -> require(n==0);
                        case 10 -> color=n==0 ? defaults.color : GocaColor.indexed(0xff00|n);
                        case 12 -> require(n==0 || n==2);
                        case 13 -> require(n==0 || n==5);
                        case 0x28 -> patterns.symbol(n==0 ? defaults.pattern : n);
                        case 0x29 -> { require(n<=10 || n==64); symbol=n==0 ? defaults.symbol : n; }
                    }
                    continue;
                }
                if (op>=0x38 && op<=0x3b) {
                    require(!filling);
                    if (op==0x3b) require(n<=2);
                    else text.attribute(op,n);
                    continue;
                }
                if (op==0x68) {
                    require(!filling && (n==0x80 || n==0xc0 || n==0xa0 || n==0xe0 || (compact && n==0x40)));
                    filling=true;
                    boundary=(n&0x40)!=0;
                    alternate=(n&0x20)==0;
                    continue;
                }
                require(i+n<=end);
                int next=i+n;
                switch (op) {
                    case 4 -> require(prolog && (n==0 || b[i]==0));
                    case 0xa0 -> {
                        require(!filling && n==6 && (u16(b,i)&0x7fff)==0);
                        if (b[i]==0) patterns.origin(x(b,i+2),y(b,i+4));
                        else patterns.origin(left+defaults.referenceX*scale,top-defaults.referenceY*scale);
                    }
                    case 0xde -> {
                        require(!filling && n==13 && u24(b,i)==0 && (b[i+3]&255)>=1
                                && (b[i+3]&255)<=253 && b[i+4]!=0);
                        int w=signed(b,i+7)-signed(b,i+5), h=signed(b,i+11)-signed(b,i+9);
                        // Bilevel custom window covered by one unscaled image.
                        require(end-next>=12 && u16(b,next)==0xd10a && u16(b,next+6)==0
                                && signed(b,next+2)==signed(b,i+5) && signed(b,next+4)==signed(b,i+11)
                                && u16(b,next+8)==w && u16(b,next+10)==h);
                        next=image(b,next+12,end,w,h,u16(b,i+3));
                        require(end-next>=2 && u16(b,next)==0x5e00);
                        next+=2;
                    }
                    case 0xdf -> { require(!filling); patterns.delete(b,i,n); }
                    case 0x33,0x34,0x35 -> {
                        require(!filling);
                        text.geometry(op,b,i,n,scale);
                    }
                    case 0x83,0xc3 -> {
                        require(!filling);
                        if (op==0xc3) {
                            require(n>=4);
                            x=x(b,i); y=y(b,i+2); i+=4;
                        }
                        if (i<next) text.draw(decoder.decode(text.font(),b,i,next-i),color,x,y,state,output,budget);
                    }
                    case 0x26 -> {
                        require(!filling && n==2);
                        int value=u16(b,i);
                        color=value==0 || value==0xff00 ? defaults.color : GocaColor.indexed(value);
                    }
                    case 0x37 -> {
                        require(!filling && (n==4 || n==6));
                        int flags=n==4 ? 0 : u16(b,i+4);
                        require(flags==0 || flags==0x8000);
                        cellWidth=Math.abs(signed(b,i))*scale;
                        cellHeight=Math.abs(signed(b,i+2))*scale;
                        if (flags==0 && (cellWidth==0 || cellHeight==0)) defaultCell();
                    }
                    case 0x82,0xc2 -> {
                        require(!filling && n%4==0 && (op==0x82 || n>0));
                        if (op==0x82) marker();
                        for (;i<next;i+=4) { x=x(b,i); y=y(b,i+2); marker(); }
                    }
                    case 0x91,0xd1 -> {
                        require(!filling && n==(op==0xd1 ? 10 : 6));
                        if (op==0xd1) { x=x(b,i); y=y(b,i+2); i+=4; }
                        require(u16(b,i)==0);
                        next=image(b,next,end,u16(b,i+2),u16(b,i+4),0);
                    }
                    case 0x60 -> {
                        require(filling && n==0 && !path.isEmpty());
                        if (!(path.getLast() instanceof Close)) path.add(new Close());
                        emit();
                        filling=false;
                    }
                    case 0x11 -> {
                        require(!filling && n==2);
                        width=unit*(u16(b,i)==0 ? defaults.width : u16(b,i)/256.0);
                    }
                    case 0x80,0xc0 -> {
                        int extra=n-(op==0x80 ? 6 : 10);
                        require((extra==0 || extra==2 || extra==4) && u16(b,i)==0x2000);
                        if (op==0xc0) { x=x(b,i+2); y=y(b,i+4); }
                        int j=next-extra;
                        int h=extra==0 ? 0 : signed(b,j), v=extra==4 ? signed(b,j+2) : h;
                        require(h>=0 && v>=0);
                        GocaShapes.box(path,x,y,x(b,j-4),y(b,j-2),h*scale/2,v*scale/2);
                        if (!filling) emit();
                    }
                    case 0xb2 -> {
                        require(!filling);
                        color=GocaColor.process(b,i,n,compact);
                    }
                    case 0x20 -> {
                        require(!filling && n%4==0);
                        type=7;
                        var multiples=new ArrayList<Double>(n/2);
                        boolean positive=false;
                        for (;i<next;i+=2) {
                            double value=u16(b,i)/256.0;
                            positive|=value>0;
                            multiples.add(value);
                        }
                        custom=positive ? multiples : List.of();
                    }
                    case 0x21 -> {
                        require(n==4);
                        if (!path.isEmpty() && !(path.getLast() instanceof Close)) path.add(new Close());
                        x=x(b,i); y=y(b,i+2);
                    }
                    case 0x22 -> {
                        require(n==8);
                        p=signed(b,i); q=signed(b,i+2); r=signed(b,i+4); s=signed(b,i+6);
                    }
                    case 0x81,0xc1,0xa5,0xe5,0x85,0xc5,0xa1,0xe1 -> {
                        if ((op&0x40)!=0) {
                            require(n>=4);
                            x=x(b,i); y=y(b,i+2); i+=4;
                        }
                        int kind=op&0xbf;
                        int step=kind==0xa5 ? 12 : kind==0xa1 ? 2 : 4;
                        require(next>i && (next-i)%step==0);
                        if (path.isEmpty() || (op&0x40)!=0 || path.getLast() instanceof Close)
                            path.add(new Move(x,y));
                        if (kind==0x85 && next-i>4) fillet(b,i,next);
                        else for (;i<next;i+=step) {
                            if (step==2) { x+=b[i]*scale; y-=b[i+1]*scale; }
                            else { x=x(b,i+step-4); y=y(b,i+step-2); }
                            path.add(step==12 ? new Cubic(x(b,i),y(b,i+2),x(b,i+4),y(b,i+6),x,y) : new To(x,y));
                        }
                    }
                    case 0x87,0xc7,0xa3,0xe3 -> arc(op,b,i,n);
                    default -> throw new IOException("Unsupported GOCA order "+Integer.toHexString(op));
                }
                i=next;
            }
            require(!filling && !prolog);
            if (!path.isEmpty()) emit();
        }

        private void marker() throws IOException {
            if (symbol==64 || cellWidth==0 || cellHeight==0) return;
            budget.reserveOutlineSegments(16);
            output.add(new Positioned(GocaShapes.marker(symbol,x,y,cellWidth,cellHeight,color,unit),state));
        }

        private int image(byte[] b,int i,int end,int w,int h,int key) throws IOException {
            require(w<=2040 && (long)h*((w+7)/8+2)<=end-i);
            budget.reserveRaster(w,h);
            int[] pixels=new int[w*h];
            int row=0;
            while (i<end) {
                int op=b[i++]&255;
                if (op==0) continue;
                require(i<end);
                int n=b[i++]&255;
                require(i+n<=end);
                if (op==0x93) {
                    require(row==h);
                    for (int j=0;j<n;j++) require(b[i+j]==0);
                    var image=new Image(x,y,w*pixelWidth,h*pixelHeight,w,h,pixels,null,
                            key==0 ? color.mask(pixels.length) : null);
                    if (key==0) output.add(new Positioned(image,state));
                    else patterns.define(key,image);
                    return i+n;
                }
                if (op==0x92) {
                    require(row<h && n==(w+7)/8);
                    for (int j=0;j<w;j++)
                        if ((b[i+j/8]&(128>>(j%8)))!=0) pixels[row*w+j]=color.argb();
                    row++;
                } else require(op==1);
                i+=n;
            }
            throw new IOException("Missing GOCA End Image");
        }

        // Fit an affine quarter-circle at each corner, tangent at intermediate midpoints.
        private void fillet(byte[] b,int i,int end) {
            for (;i+4<end;i+=4) {
                double cx=x(b,i), cy=y(b,i+2), ex=x(b,i+4), ey=y(b,i+6);
                if (i+8<end) { ex=(cx+ex)/2; ey=(cy+ey)/2; }
                // Unit quadrant mapped from the two tangents. Use shorter pieces for large radii.
                if (Math.max(Math.hypot(cx-x,cy-y),Math.hypot(cx-ex,cy-ey))<10)
                    path.add(GocaShapes.corner(x,y,cx,cy,ex,ey));
                else appendArc(new Transform(cx-ex,cy-ey,cx-x,cy-y,x+ex-cx,y+ey-cy),0,Math.PI/2);
                x=ex; y=ey;
            }
        }

        private double angle(byte[] b,int i) throws IOException {
            require(b[i]>=0);
            return Math.toRadians((u16(b,i)+u16(b,i+2)/65536.0)%360);
        }

        // Transform circular cubic segments of at most 45 degrees by GSAP's matrix.
        private void arc(int op,byte[] b,int i,int n) throws IOException {
            boolean given=(op&0x40)!=0, partial=(op&0x20)!=0;
            require(n==(partial?14:2)+(given?4:0) && path.isEmpty());
            if (given) { x=x(b,i); y=y(b,i+2); i+=4; }
            double cx=x,cy=y;
            if (partial) { cx=x(b,i); cy=y(b,i+2); i+=4; }
            double k=scale*u16(b,i)/256.0;
            double start=partial?angle(b,i+2):0;
            double sweep=partial?angle(b,i+6):2*Math.PI;
            require(k>0 && sweep>0);
            var matrix=new Transform(k*p,-k*s,k*r,-k*q,cx,cy);
            var first=matrix.apply(Math.cos(start),Math.sin(start));
            if (partial) {
                path.add(new Move(x,y));
                path.add(new To(first.x(),first.y()));
            } else path.add(new Move(first.x(),first.y()));
            appendArc(matrix,start,sweep);
            if (partial) {
                var last=matrix.apply(Math.cos(start+sweep),Math.sin(start+sweep));
                x=last.x(); y=last.y();
            } else path.add(new Close());
            if (!filling) emit();
        }

        private void appendArc(Transform matrix,double start,double sweep) {
            int count=(int)Math.ceil(sweep/(Math.PI/4));
            double step=sweep/count, h=4.0/3*Math.tan(step/4);
            for (int j=0;j<count;j++) {
                double a=start+j*step, z=a+step;
                var c1=matrix.apply(Math.cos(a)-h*Math.sin(a),Math.sin(a)+h*Math.cos(a));
                var c2=matrix.apply(Math.cos(z)+h*Math.sin(z),Math.sin(z)-h*Math.cos(z));
                var end=matrix.apply(Math.cos(z),Math.sin(z));
                path.add(new Cubic(c1.x(),c1.y(),c2.x(),c2.y(),end.x(),end.y()));
            }
        }
    }
}
