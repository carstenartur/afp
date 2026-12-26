package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Read sfnt strikes that the HarfBuzz PNG accessor cannot expose. Offsets stay table-local. */
final class BitmapStrikes {
    private final ByteBuffer sbix,locations,data;
    private final int glyphs;
    BitmapStrikes(Map<String,ByteBuffer> tables,int glyphs) {
        this.glyphs=glyphs;
        sbix=tables.get("sbix");
        locations=tables.getOrDefault("CBLC",tables.get("EBLC"));
        data=tables.getOrDefault("CBDT",tables.get("EBDT"));
    }

    private static int u(ByteBuffer b,int p) { return Short.toUnsignedInt(b.getShort(p)); }
    private static int octet(ByteBuffer b,int p) { return Byte.toUnsignedInt(b.get(p)); }
    private static int offset(ByteBuffer b,int p) throws IOException {
        int v=b.getInt(p);
        if (v<0) throw new IOException("Invalid bitmap offset");
        return v;
    }

    PageModel.Image read(int id,double x,double y,double em,DocumentBudget budget) throws IOException {
        try {
            if (sbix!=null) {
                var image=apple(id,x,y,em,budget);
                if (image!=null) return image;
            }
            if (locations==null || data==null) return null;
            int n=offset(locations,4),best=-1;
            if (n>256) throw new IOException("Too many bitmap strikes");
            for (int i=0;i<n;i++) {
                int p=8+48*i;
                if (id<u(locations,p+40) || id>u(locations,p+42)) continue;
                if (best<0 || closer(octet(locations,p+45),octet(locations,best+45),em)) best=p;
            }
            if (best<0) return null;
            int px=octet(locations,best+44),py=octet(locations,best+45),depth=octet(locations,best+46);
            if (px==0 || py==0) throw new IOException("Missing bitmap scale");
            var directory=locations.slice(offset(locations,best),offset(locations,best+4));
            var raw=new Raw(directory,offset(locations,best+8),depth,budget);
            var pixels=raw.decode(id,0);
            if (pixels==null) return null;
            return new PageModel.Image(x+pixels.left*em/px,y-pixels.top*em/py,pixels.w*em/px,pixels.h*em/py,
                    pixels.w,pixels.h,pixels.argb);
        } catch (IndexOutOfBoundsException | ArithmeticException | IllegalArgumentException e) {
            throw new IOException("Malformed bitmap strike",e);
        }
    }

    private static boolean closer(int next,int old,double em) {
        double target=em*6;
        return old<target ? next>old : next>=target && next<old;
    }

    private PageModel.Image apple(int id,double x,double y,double em,DocumentBudget budget) throws IOException {
        int count=offset(sbix,4),best=-1,ppem=0;
        if (u(sbix,0)!=1 || count>256) throw new IOException("Invalid sbix directory");
        for (int i=0;i<count;i++) {
            int p=offset(sbix,8+4*i),size=u(sbix,p);
            if (size>0 && (best<0 || closer(size,ppem,em))) { best=i; ppem=size; }
        }
        if (best<0) return null;
        int pos=offset(sbix,8+4*best),limit=best+1<count?offset(sbix,12+4*best):sbix.limit();
        var strike=sbix.slice(pos,limit-pos);
        int left=0,bottom=0;
        for (int i=0;i<32;i++) {
            if (id>=glyphs) throw new IOException("Invalid sbix reference");
            int start=offset(strike,4+4*id),end=offset(strike,8+4*id);
            if (start==end && i==0) return null;
            if (start<8+4*glyphs || end-start<8) throw new IOException("Invalid sbix glyph");
            var glyph=strike.slice(start,end-start);
            if (i==0) { left=glyph.getShort(0); bottom=glyph.getShort(2); }
            if (glyph.getInt(4)==0x64757065) {
                id=u(glyph,8);
                continue;
            }
            String format=switch (glyph.getInt(4)) {
                case 0x6a706720 -> "JPEG";
                case 0x74696666 -> "TIFF";
                case 0x706e6720 -> "PNG";
                default -> throw new IOException("Unsupported sbix graphic type");
            };
            int length=glyph.limit()-8;
            if (length>4_194_304) throw new IOException("Oversized sbix image");
            budget.reserveEncodedBytes(length);
            var bytes=new byte[length];
            glyph.get(8,bytes);
            var image=decodeImage(bytes,format,budget);
            double scale=em/ppem;
            return new PageModel.Image(x+left*scale,y-(bottom+image.h)*scale,image.w*scale,image.h*scale,
                    image.w,image.h,image.argb);
        }
        throw new IOException("Too many sbix references");
    }

    record Pixels(int w,int h,int left,int top,int[] argb) {}

    static Pixels decodeImage(byte[] bytes,String format,DocumentBudget budget) throws IOException {
        try (var stream=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReadersByFormatName(format);
            if (!readers.hasNext()) throw new IOException("Missing ImageIO reader for "+format);
            var decoder=readers.next();
            try {
                decoder.setInput(stream,false,true);
                int w=decoder.getWidth(0),h=decoder.getHeight(0);
                GlyphInput.checkSize(w,h,budget);
                var image=decoder.read(0);
                return new Pixels(w,h,0,0,image.getRGB(0,0,w,h,null,0,w));
            } finally { decoder.dispose(); }
        }
    }

    private final class Raw {
        private final ByteBuffer table;
        private final int count,depth;
        private final DocumentBudget budget;
        private int work=65536;
        Raw(ByteBuffer table,int count,int depth,DocumentBudget budget) {
            this.table=table; this.count=count; this.depth=depth; this.budget=budget;
        }

        Pixels decode(int id,int level) throws IOException {
            if (level>12 || id>=glyphs || count>table.limit()/8) throw new IOException("Invalid bitmap component");
            for (int i=0;i<count;i++) {
                if (--work<0) throw new IOException("Bitmap lookup limit exceeded");
                int first=u(table,8*i),last=u(table,8*i+2);
                if (id<first || id>last) continue;
                var sub=table.slice(offset(table,8*i+4),table.limit()-offset(table,8*i+4));
                int index=u(sub,0),format=u(sub,2),start,end,k=id-first;
                if (format>=17 && format<=19) return null; // PNG, handled by HarfBuzz
                switch (index) {
                    case 1 -> { start=offset(sub,8+4*k); end=offset(sub,12+4*k); }
                    case 3 -> { start=u(sub,8+2*k); end=u(sub,10+2*k); }
                    case 4 -> {
                        k=search(sub,12,offset(sub,8),4,id);
                        if (k<0) return null;
                        start=u(sub,14+4*k); end=u(sub,18+4*k);
                    }
                    case 2,5 -> {
                        if (index==5) k=search(sub,24,offset(sub,20),2,id);
                        if (k<0) return null;
                        int size=offset(sub,8);
                        start=Math.multiplyExact(k,size); end=Math.addExact(start,size);
                    }
                    default -> throw new IOException("Unknown bitmap index format");
                }
                if (start==end) return null;
                var bytes=data.slice(Math.addExact(offset(sub,4),start),end-start);
                if (format==5 && index!=2 && index!=5) throw new IOException("Missing bitmap metrics");
                ByteBuffer metrics=format==5?sub.slice(12,8):bytes;
                int h=octet(metrics,0),w=octet(metrics,1);
                GlyphInput.checkSize(w,h,budget);
                var argb=new int[w*h];
                int prefix=switch (format) {
                    case 1,2 -> 5;
                    case 5 -> 0;
                    case 8 -> 6;
                    case 6,7,9 -> 8;
                    default -> throw new IOException("Unknown bitmap image format");
                };
                if (format==8 || format==9) {
                    int parts=u(bytes,prefix);
                    for (int j=0;j<parts;j++) {
                        int p=prefix+2+4*j;
                        var child=decode(u(bytes,p),level+1);
                        int left=bytes.get(p+2),top=bytes.get(p+3);
                        if (child==null || left<0 || top<0 || left+child.w>w || top+child.h>h)
                            throw new IOException("Invalid bitmap component bounds");
                        for (int row=0;row<child.h;row++) for (int col=0;col<child.w;col++) {
                            int color=child.argb[row*child.w+col];
                            if ((color>>>24)!=0) argb[(row+top)*w+left+col]=color;
                        }
                    }
                } else {
                    if (depth!=1 && depth!=2 && depth!=4 && depth!=8 && depth!=32)
                        throw new IOException("Unsupported bitmap depth");
                    int stride=w*depth;
                    if (format==1 || format==6) stride=(stride+7)&~7;
                    budget.reserveEncodedBytes((stride*h+7)/8);
                    for (int row=0;row<h;row++) for (int col=0;col<w;col++) {
                        int bit=row*stride+col*depth,p=prefix+bit/8;
                        if (depth==32) argb[row*w+col]=straight(Integer.reverseBytes(bytes.getInt(p)));
                        else {
                            int mask=(1<<depth)-1;
                            int value=(octet(bytes,p)>>(8-depth-(bit&7)))&mask;
                            argb[row*w+col]=(value*255/mask)<<24;
                        }
                    }
                }
                return new Pixels(w,h,metrics.get(2),metrics.get(3),argb);
            }
            return null;
        }

        private int search(ByteBuffer sub,int p,int n,int stride,int id) throws IOException {
            if (n>(sub.limit()-p)/stride) throw new IOException("Invalid sparse bitmap index");
            int lo=0,hi=n;
            while (lo<hi) {
                int mid=(lo+hi)>>>1;
                if (u(sub,p+stride*mid)<id) lo=mid+1; else hi=mid;
            }
            return lo<n && u(sub,p+stride*lo)==id?lo:-1;
        }
    }

    static int straight(int pixel) {
        int alpha=pixel>>>24;
        if (alpha==0 || alpha==255) return pixel;
        int result=alpha<<24;
        for (int shift=0;shift<=16;shift+=8)
            result|=Math.min(255,(((pixel>>>shift)&255)*255+alpha/2)/alpha)<<shift;
        return result;
    }
}
