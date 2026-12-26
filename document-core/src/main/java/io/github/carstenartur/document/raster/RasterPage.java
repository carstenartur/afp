package io.github.carstenartur.document.raster;

import io.github.carstenartur.document.Page;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.Supplier;

/** Bounded, synchronous page replay. Publish pixels only after successful replay. */
public final class RasterPage implements Page.Canvas, Page.Pen, ScanConverter.Segments {
    private final int width, height;
    private final int[] pixels;
    private final ScanConverter scan;
    @FunctionalInterface public interface Jpeg {
        int[] decode(byte[] encoded,int width,int height) throws IOException;
    }
    private Jpeg decoder;
    public record Tile(int x,int y,int width,int height,int[] argb) {}
    @FunctionalInterface public interface TextPainter {
        Tile draw(String family,String text,double size,int color,double a,double b,double c,double d,
                  double x,double y) throws IOException;
    }
    private TextPainter painter;
    private final ArrayDeque<State> stack = new ArrayDeque<>();
    private record State(double a,double b,double c,double d,double e,double f,
                         int left,int top,int right,int bottom,int ql,int qt,int qr,int qb) {}
    private State m;
    private final short[][] clips=new short[65][];
    private short[] strokeMask;
    private final double[] strokeVertices=new double[1024];
    private long maskBytes;

    private final int[] kinds = new int[3456];
    private final double[] points = new double[kinds.length*6];
    private int count,index;
    private long remaining = 128_000_000;

    private RasterPage(Page page,int w,int h) {
        if(w<=0 || h<=0 || w>16384 || h>16384 || (long)w*h>4_000_000
                || !(page.width()>0 && page.height()>0))
            throw new IllegalArgumentException("Invalid raster size");
        width=w;
        height=h;
        pixels=new int[w*h];
        scan=new ScanConverter(pixels,w,h);
    }

    private void replay(Page page,int fullHeight,int top,int rows) throws IOException {
        Arrays.fill(pixels,0xffffffff);
        m=new State(width/page.width(),0,0,fullHeight/page.height(),0,-top,0,0,width,rows,0,0,width*4,rows*4);
        scan.clip=null;
        scan.samplesLeft=512_000_000;
        maskBytes=0;
        remaining=128_000_000;
        bounds();
        page.replay(this);
        if(!stack.isEmpty())throw new IOException("Unbalanced graphics state");
    }

    @FunctionalInterface public interface BandSink {
        /** Borrowed row-major ARGB buffer, valid only during this call. */
        void accept(int firstRow,int validRows,int[] pixels) throws IOException;
    }

    private static void checkBand(int width,int height,int top,int rows){
        if(height<1 || height>16384 || (long)width*height>64_000_000 ||
                top<0 || rows<=0 || rows>height-top)
            throw new IllegalArgumentException("Invalid raster band");
    }

    /** Replay a repeatable page into one reusable strip. Discard partial output on failure. */
    public static void renderBands(Page page,int width,int height,int rows,BandSink sink) throws IOException {
        renderBands(page,width,height,rows,null,null,sink);
    }

    public static void renderBands(Page page,int width,int height,int rows,Jpeg jpeg,TextPainter text,
                                   BandSink sink) throws IOException {
        rows=Math.min(rows,height);
        checkBand(width,height,0,rows);
        var target=new RasterPage(page,width,rows);
        target.decoder=jpeg;
        target.painter=text;
        for(int top=0;top<height;top+=rows){
            int valid=Math.min(rows,height-top);
            target.replay(page,height,top,valid);
            sink.accept(top,valid,target.pixels);
        }
    }

    /** Scale the full page to the requested dimensions on an opaque white background. */
    public static int[] render(Page page,int width,int height) throws IOException {
        var target=new RasterPage(page,width,height);
        target.replay(page,height,0,height);
        return target.pixels;
    }

    public static String rgba(Page page,int width,int height) throws IOException {
        return rgba(page,width,height,null,null);
    }

    public static String rgba(Page page,int width,int height,Jpeg decoder,TextPainter painter) throws IOException {
        return rgbaBand(page,width,height,0,height,decoder,painter);
    }

    public static String rgbaBand(Page page,int width,int fullHeight,int top,int rows,
                                  Jpeg decoder,TextPainter painter) throws IOException {
        checkBand(width,fullHeight,top,rows);
        var target=new RasterPage(page,width,rows);
        target.decoder=decoder;
        target.painter=painter;
        target.replay(page,fullHeight,top,rows);
        int[] pixels=target.pixels;
        byte[] bytes=new byte[pixels.length*4];
        int i=0;
        for(int p:pixels) {
            bytes[i++]=(byte)(p>>>16);
            bytes[i++]=(byte)(p>>>8);
            bytes[i++]=(byte)p;
            bytes[i++]=(byte)255;
        }
        return new String(bytes,java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    @Override public void save() {
        if(stack.size()>=64) throw new IllegalArgumentException("Graphics stack limit");
        clips[stack.size()]=scan.clip;
        stack.push(m);
    }

    @Override public void restore() {
        m=stack.pop();
        short[] previous=clips[stack.size()];
        clips[stack.size()]=null;
        if(scan.clip!=null && previous!=scan.clip)maskBytes-=2L*pixels.length;
        scan.clip=previous;
        bounds();
    }

    private static int sample(double position){return (int)Math.ceil(position*4-.5);}

    private void bounds() {
        scan.ql=m.ql;
        scan.qr=m.qr;
        scan.qt=m.qt;
        scan.qb=m.qb;
        scan.window.left=m.left;
        scan.window.right=m.right;
        scan.window.top=m.top;
        scan.window.bottom=m.bottom;
    }

    @Override public void transform(double a,double b,double c,double d,double e,double f) {
        m=new State(m.a*a+m.c*b,m.b*a+m.d*b,m.a*c+m.c*d,m.b*c+m.d*d,
                m.a*e+m.c*f+m.e,m.b*e+m.d*f+m.f,m.left,m.top,m.right,m.bottom,m.ql,m.qt,m.qr,m.qb);
    }

    private void point(int at,double x,double y) {
        double u=m.a*x+m.c*y+m.e,v=m.b*x+m.d*y+m.f;
        if (!(Math.abs(u)<1e7 && Math.abs(v)<1e7)) throw new IllegalArgumentException("Invalid path");
        points[at]=u;
        points[at+1]=-v;
    }

    private int add(int kind) {
        if(count==kinds.length) throw new UnsupportedOperationException("Path exceeds portable raster limit");
        kinds[count]=kind;
        return 6*count++;
    }

    @Override public void move(double x,double y){point(add(MOVE),x,y);}
    @Override public void line(double x,double y){point(add(LINE),x,y);}
    @Override public void close(){add(CLOSE);}
    @Override public void curve(double a,double b,double c,double d,double x,double y){
        int at=add(CUBIC);
        point(at,a,b);point(at+2,c,d);point(at+4,x,y);
    }

    @Override public boolean isDone(){return index==count;}
    @Override public void next(){index++;}
    @Override public int currentSegment(double[] data){
        System.arraycopy(points,index*6,data,0,6);
        return kinds[index];
    }

    private void trace(Page.Shape shape) {
        index=count=0;
        shape.trace(this);
    }

    @Override public void clip(Page.Shape shape,boolean evenOdd) {
        trace(shape);
        int n=count;
        if(n>0 && kinds[n-1]==CLOSE)n--;
        if(n==5 && kinds[4]==LINE && points[24]==points[0] && points[25]==points[1])n--;
        if(n!=4){maskClip(evenOdd);return;}
        for(int i=0;i<4;i++) {
            int j=i*6,k=(j+6)%24,l=(k+6)%24;
            if(kinds[i]!=(i==0?MOVE:LINE) ||
                    !(points[j]==points[k] && points[k+1]==points[l+1]
                      || points[j+1]==points[k+1] && points[k]==points[l]))
                {maskClip(evenOdd);return;}
        }
        int l=Math.max(m.ql,sample(Math.min(points[0],points[12])));
        int r=Math.min(m.qr,sample(Math.max(points[0],points[12])));
        int t=Math.max(m.qt,sample(-Math.max(points[1],points[13])));
        int b=Math.min(m.qb,sample(-Math.min(points[1],points[13])));
        m=new State(m.a,m.b,m.c,m.d,m.e,m.f,l>>2,t>>2,(r+3)>>2,(b+3)>>2,l,t,r,b);
        bounds();
    }

    private void maskClip(boolean evenOdd){
        spend(pixels.length);
        if(maskBytes+2L*pixels.length>32_000_000)throw new IllegalArgumentException("Clip memory limit");
        short[] mask=new short[pixels.length];
        scan.collect=mask;
        try {
            if(!scan.fill(this,evenOdd,0))throw new UnsupportedOperationException("Complex clip limit");
        } finally { scan.collect=null; }
        if(scan.clip!=null){
            for(int i=0;i<mask.length;i++)mask[i]&=scan.clip[i];
        }
        if(scan.clip==null || stack.size()>0 && clips[stack.size()-1]==scan.clip)
            maskBytes+=2L*pixels.length;
        scan.clip=mask;
    }

    private void blend(int at,int color){
        int alpha=color>>>24;
        int mask=scan.clip==null?65535:scan.clip[at]&65535;
        if(((m.ql|m.qt|m.qr|m.qb)&3)!=0){
            int x=(at%width)*4,y=(at/width)*4;
            int lo=Math.max(0,m.ql-x),hi=Math.min(4,m.qr-x);
            int top=Math.max(0,m.qt-y),bottom=Math.min(4,m.qb-y);
            if(lo>=hi || top>=bottom)return;
            mask&=((1<<hi)-(1<<lo))*0x1111;
            mask&=(1<<(4*bottom))-(1<<(4*top));
        }
        if(mask!=65535)alpha=(alpha*Integer.bitCount(mask)+8)/16;
        if(alpha!=0)pixels[at]=ScanConverter.over(pixels[at],color,alpha);
    }

    private void spend(long work) {
        if((remaining-=work)<0) throw new IllegalArgumentException("Raster work limit");
    }

    @Override public void path(Page.Shape shape,boolean evenOdd,Integer fill,Integer ink,Page.Stroke stroke){
        if(m.left>=m.right || m.top>=m.bottom)return;
        trace(shape);
        double x0=Double.POSITIVE_INFINITY,x1=-x0,y0=x0,y1=x1;
        for(int j=0;j<count;j++) for(int i=6*j;i<6*j+(kinds[j]==CLOSE?0:kinds[j]==CUBIC?6:2);i+=2){
            x0=Math.min(x0,points[i]);x1=Math.max(x1,points[i]);
            y0=Math.min(y0,-points[i+1]);y1=Math.max(y1,-points[i+1]);
        }
        if(x0>x1)return;
        double scale=Math.hypot(m.a,m.b)+Math.hypot(m.c,m.d);
        double margin=2+(ink==null?0:scale*stroke.width()*Math.max(2,stroke.join()==0?stroke.miter():2));
        if(x1+margin<m.left || x0-margin>m.right || y1+margin<m.top || y0-margin>m.bottom)return;
        spend((long)Math.min(width,2+x1-x0)*(long)Math.min(height,2+y1-y0)+count);
        if(fill!=null && fill>>>24==255){
            if(!scan.fill(this,evenOdd,fill))throw new UnsupportedOperationException("Unsupported portable fill");
        }else if(fill!=null){
            beginMask();
            try {
                if(!scan.fill(this,evenOdd,0))throw new UnsupportedOperationException("Unsupported portable fill");
            } finally { scan.collect=null; }
            flushMask(fill);
        }
        if(ink!=null){
            beginMask();
            try {
                var outline=new StrokeOutline(stroke,Math.max(Math.hypot(m.a,m.b),Math.hypot(m.c,m.d)),strokeVertices,this::polygon);
                shape.trace(outline);
                outline.finish();
            } finally { scan.collect=null; }
            flushMask(ink);
        }
    }

    private void beginMask(){
        if(strokeMask==null)strokeMask=new short[pixels.length];
        scan.collect=strokeMask;
        scan.firstTouched=height;
        scan.lastTouched=-1;
    }

    private void flushMask(int color){
        if(scan.firstTouched>scan.lastTouched)return;
        for(int row=scan.firstTouched;row<=scan.lastTouched;row++){
            int from=scan.begin[row],to=scan.end[row];
            if(from>=to)continue;
            scan.begin[row]=width;
            scan.end[row]=0;
            spend(to-from);
            blendRow(color,row*width+from,row*width+to);
        }
    }

    private void blendRow(int color,int from,int to){
        for(int i=from;i<to;i++){
            int mask=strokeMask[i]&65535;
            if(mask==0)continue;
            strokeMask[i]=0;
            if(scan.clip!=null)mask&=scan.clip[i];
            int alpha=((color>>>24)*Integer.bitCount(mask)+8)/16;
            if(alpha!=0)pixels[i]=ScanConverter.over(pixels[i],color,alpha);
        }
    }

    private void polygon(double[] xy,int n){
        index=count=0;
        for(int i=0;i<n;i++)point(add(i==0?MOVE:LINE),xy[2*i],xy[2*i+1]);
        if(!scan.fill(this,false,0))throw new UnsupportedOperationException("Stroke geometry limit");
    }

    @Override public void pixels(int w,int h,int[] argb) throws IOException {
        double det=m.a*m.d-m.b*m.c;
        if(w<1 || h<1 || (long)w*h!=argb.length || !Double.isFinite(det) || det==0)
            throw new IOException("Invalid raster geometry");
        int left=Math.max(m.left,(int)Math.floor(m.e+Math.min(0,m.a)+Math.min(0,m.c)));
        int right=Math.min(m.right,(int)Math.ceil(m.e+Math.max(0,m.a)+Math.max(0,m.c)));
        int top=Math.max(m.top,(int)Math.floor(m.f+Math.min(0,m.b)+Math.min(0,m.d)));
        int bottom=Math.min(m.bottom,(int)Math.ceil(m.f+Math.max(0,m.b)+Math.max(0,m.d)));
        if(left>=right || top>=bottom)return;
        spend((long)(right-left)*(bottom-top));
        for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
            double dx=x+.5-m.e,dy=y+.5-m.f;
            double u=(m.d*dx-m.c*dy)/det,v=(m.a*dy-m.b*dx)/det;
            if(u>=0 && u<1 && v>=0 && v<1){
                int src=argb[(int)(v*h)*w+(int)(u*w)],i=y*width+x;
                if(argb==decoded && m.b==0 && m.c==0 && Math.abs(m.a)<w && Math.abs(m.d)<h)
                    src=average(argb,w,h,u*w,v*h,w/Math.abs(m.a),h/Math.abs(m.d));
                blend(i,src);
            }
        }
    }

    // Bounded box filter for minified opaque JPEGs. Avoid blurring masks or magnified scans.
    private static int average(int[] src,int w,int h,double x,double y,double dx,double dy){
        int r=0,g=0,b=0;
        for(int j=0;j<4;j++){
            int base=w*Math.max(0,Math.min(h-1,(int)(y+dy*(j-1.5)*.25)));
            for(int i=0;i<4;i++){
                int pixel=src[base+Math.max(0,Math.min(w-1,(int)(x+dx*(i-1.5)*.25)))];
                r+=pixel>>16&255;
                g+=pixel>>8&255;
                b+=pixel&255;
            }
        }
        return 0xff000000|((r+8)>>4)<<16|((g+8)>>4)<<8|((b+8)>>4);
    }

    @Override public void shade(Page.Gradient g) {
        var coords=g.coordinates();
        boolean radial=coords.size()==6;
        double x0=coords.get(0),y0=coords.get(1);
        double dx=coords.get(radial?3:2)-x0,dy=coords.get(radial?4:3)-y0;
        double radius=radial?coords.get(2):0;
        double size=radial?coords.get(5)-radius:dx*dx+dy*dy;
        double det=m.a*m.d-m.b*m.c;
        if(radial && (dx!=0 || dy!=0) || size==0 || det==0 || !Double.isFinite(det))
            throw new UnsupportedOperationException("Unsupported gradient geometry");
        if(m.left>=m.right || m.top>=m.bottom)return;
        spend((long)(m.right-m.left)*(m.bottom-m.top));
        for(int y=m.top;y<m.bottom;y++)for(int x=m.left;x<m.right;x++){
            double u=x+.5-m.e,v=y+.5-m.f;
            double px=(m.d*u-m.c*v)/det-x0,py=(m.a*v-m.b*u)/det-y0;
            double t=(radial?Math.hypot(px,py)-radius:px*dx+py*dy)/size;
            if(t<0 && !g.extendStart() || t>1 && !g.extendEnd())continue;
            int lo=0,hi=g.stops().size()-1;
            while(hi-lo>1){
                int mid=(lo+hi)>>>1;
                if(t<g.stops().get(mid).offset())hi=mid;
                else lo=mid;
            }
            var a=g.stops().get(lo);
            var b=g.stops().get(hi);
            double f=Math.min(1,Math.max(0,(t-a.offset())/(b.offset()-a.offset())));
            blend(y*width+x,0xff000000|mix(a.red(),b.red(),f)<<16|
                    mix(a.green(),b.green(),f)<<8|mix(a.blue(),b.blue(),f));
        }
    }

    private static int mix(double a,double b,double t){return (int)Math.round(255*(a+(b-a)*t));}

    @Override public void text(String family,String text,double size,double x,double y,int color) throws IOException {
        if(painter==null || family.startsWith("Vertical"))
            throw new UnsupportedOperationException("Portable raster requires resolved text outlines");
        spend(1L+text.length());
        var tile=painter.draw(family,text,size,color,m.a,m.b,m.c,m.d,m.a*x+m.c*y+m.e,m.b*x+m.d*y+m.f);
        if(tile==null)throw new IOException("Text raster unavailable");
        if(tile.x<0 || tile.y<0 || tile.width<0 || tile.height<0 ||
                tile.x>width-tile.width || tile.y>height-tile.height ||
                (long)tile.width*tile.height!=tile.argb.length)throw new IOException("Invalid text raster bounds");
        spend(tile.argb.length);
        for(int v=Math.max(m.top,tile.y);v<Math.min(m.bottom,tile.y+tile.height);v++){
            for(int u=Math.max(m.left,tile.x);u<Math.min(m.right,tile.x+tile.width);u++){
                int pixel=tile.argb[(v-tile.y)*tile.width+u-tile.x];
                int at=v*width+u;
                blend(at,pixel);
            }
        }
    }

    private Object lastKey;
    private int[] decoded;
    @Override public void jpeg(Object key,int w,int h,Supplier<byte[]> source) throws IOException {
        if(m.e+Math.max(0,m.a*w)+Math.max(0,m.c*h)<=m.left ||
                m.e+Math.min(0,m.a*w)+Math.min(0,m.c*h)>=m.right ||
                m.f+Math.max(0,m.b*w)+Math.max(0,m.d*h)<=m.top ||
                m.f+Math.min(0,m.b*w)+Math.min(0,m.d*h)>=m.bottom)return;
        if(decoder==null)throw new UnsupportedOperationException("JPEG decoder required");
        if(w<=0 || h<=0 || (long)w*h>4_000_000)throw new IOException("JPEG raster limit");
        spend((long)w*h);
        if(key==null || key!=lastKey || decoded==null){
            decoded=decoder.decode(source.get(),w,h);
            lastKey=key;
        }
        int[] data=decoded;
        save();
        transform(w,0,0,h,0,0);
        pixels(w,h,data);
        restore();
    }
}
