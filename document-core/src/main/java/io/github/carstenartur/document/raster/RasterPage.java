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
                         int left,int top,int right,int bottom) {}
    private State m;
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
        Arrays.fill(pixels,0xffffffff);
        scan=new ScanConverter(pixels,w,h);
        m=new State(w/page.width(),0,0,h/page.height(),0,0,0,0,w,h);
    }

    /** Scale the full page to the requested dimensions on an opaque white background. */
    public static int[] render(Page page,int width,int height) throws IOException {
        var target=new RasterPage(page,width,height);
        page.replay(target);
        if(!target.stack.isEmpty()) throw new IOException("Unbalanced graphics state");
        return target.pixels;
    }

    public static String rgba(Page page,int width,int height) throws IOException {
        return rgba(page,width,height,null,null);
    }

    public static String rgba(Page page,int width,int height,Jpeg decoder,TextPainter painter) throws IOException {
        var target=new RasterPage(page,width,height);
        target.decoder=decoder;
        target.painter=painter;
        page.replay(target);
        if(!target.stack.isEmpty())throw new IOException("Unbalanced graphics state");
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
        stack.push(m);
    }

    @Override public void restore() {
        m=stack.pop();
        bounds();
    }

    private void bounds() {
        scan.window.left=m.left;
        scan.window.right=m.right;
        scan.window.top=m.top;
        scan.window.bottom=m.bottom;
    }

    @Override public void transform(double a,double b,double c,double d,double e,double f) {
        m=new State(m.a*a+m.c*b,m.b*a+m.d*b,m.a*c+m.c*d,m.b*c+m.d*d,
                m.a*e+m.c*f+m.e,m.b*e+m.d*f+m.f,m.left,m.top,m.right,m.bottom);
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
        if(n!=4) throw new UnsupportedOperationException("Only rectangular clips supported");
        for(int i=0;i<4;i++) {
            int j=i*6,k=(j+6)%24,l=(k+6)%24;
            if(kinds[i]!=(i==0?MOVE:LINE) ||
                    !(points[j]==points[k] && points[k+1]==points[l+1]
                      || points[j+1]==points[k+1] && points[k]==points[l]))
                throw new UnsupportedOperationException("Only rectangular clips supported");
        }
        int x0=(int)Math.floor(Math.min(points[0],points[12])+.5);
        int x1=(int)Math.floor(Math.max(points[0],points[12])+.5);
        int y0=(int)Math.floor(-Math.max(points[1],points[13])+.5);
        int y1=(int)Math.floor(-Math.min(points[1],points[13])+.5);
        m=new State(m.a,m.b,m.c,m.d,m.e,m.f,Math.max(x0,m.left),Math.max(y0,m.top),
                Math.min(x1,m.right),Math.min(y1,m.bottom));
        bounds();
    }

    private void spend(long work) {
        if((remaining-=work)<0) throw new IllegalArgumentException("Raster work limit");
    }

    @Override public void path(Page.Shape shape,boolean evenOdd,Integer fill,Integer ink,Page.Stroke stroke){
        if(m.left>=m.right || m.top>=m.bottom)return;
        trace(shape);
        double x0=width,x1=0,y0=height,y1=0;
        for(int j=0;j<count;j++) for(int i=6*j;i<6*j+(kinds[j]==CLOSE?0:kinds[j]==CUBIC?6:2);i+=2){
            x0=Math.min(x0,points[i]);x1=Math.max(x1,points[i]);
            y0=Math.min(y0,-points[i+1]);y1=Math.max(y1,-points[i+1]);
        }
        spend((long)Math.min(width,2+x1-x0)*(long)Math.min(height,2+y1-y0)+count);
        if(fill!=null && (fill>>>24!=255 || !scan.fill(this,evenOdd,fill)))
            throw new UnsupportedOperationException("Unsupported portable fill ("+count+" operations, alpha "+(fill>>>24)+")");
        if(ink!=null){
            if(count!=2 || kinds[0]!=MOVE || kinds[1]!=LINE || stroke.cap()==1 || !stroke.dash().isEmpty()
                    || ink>>>24!=255 || !(stroke.width()>0))
                throw new UnsupportedOperationException("Unsupported portable stroke ("+count+" operations, cap "
                        +stroke.cap()+", dash "+stroke.dash().size()+")");
            // Expand in user space first. Under a shear the end caps are no longer perpendicular.
            double det=m.a*m.d-m.b*m.c,dx=points[6]-points[0],dy=points[1]-points[7];
            double ux=(m.d*dx-m.c*dy)/det,uy=(m.a*dy-m.b*dx)/det;
            double length=Math.hypot(ux,uy);
            if(length==0 && stroke.cap()==0)return;
            if(!(length>0 && Double.isFinite(length)))throw new UnsupportedOperationException("Degenerate stroke");
            double half=stroke.width()*.5;
            ux*=half/length;uy*=half/length;
            double nx=-m.a*uy+m.c*ux,ny=m.b*uy-m.d*ux;
            double ex=stroke.cap()==2?m.a*ux+m.c*uy:0,ey=stroke.cap()==2?-m.b*ux-m.d*uy:0;
            double ax=points[0]-ex,ay=points[1]-ey,bx=points[6]+ex,by=points[7]+ey;
            spend((long)Math.min(width,2+Math.abs(bx-ax)+2*Math.abs(nx))*
                    (long)Math.min(height,2+Math.abs(by-ay)+2*Math.abs(ny)));
            index=count=0;
            vertex(MOVE,ax+nx,ay+ny);vertex(LINE,bx+nx,by+ny);
            vertex(LINE,bx-nx,by-ny);vertex(LINE,ax-nx,ay-ny);
            if(!scan.fill(this,false,ink))throw new UnsupportedOperationException("Invalid stroke");
        }
    }

    private void vertex(int kind,double x,double y){
        int at=add(kind);
        points[at]=x;points[at+1]=y;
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
                pixels[i]=ScanConverter.over(pixels[i],src,src>>>24);
            }
        }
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
            pixels[y*width+x]=0xff000000|mix(a.red(),b.red(),f)<<16|
                    mix(a.green(),b.green(),f)<<8|mix(a.blue(),b.blue(),f);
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
                pixels[at]=ScanConverter.over(pixels[at],pixel,pixel>>>24);
            }
        }
    }

    @Override public void jpeg(Object key,int w,int h,Supplier<byte[]> source) throws IOException {
        if(decoder==null)throw new UnsupportedOperationException("JPEG decoder required");
        if(w<=0 || h<=0 || (long)w*h>4_000_000)throw new IOException("JPEG raster limit");
        spend((long)w*h);
        int[] data=decoder.decode(source.get(),w,h);
        save();
        transform(w,0,0,h,0,0);
        pixels(w,h,data);
        restore();
    }
}
