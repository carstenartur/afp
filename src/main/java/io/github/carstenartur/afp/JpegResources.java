package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;

/** Print-file JPEG object containers. Retain the compressed image once across placements. */
final class JpegResources {
    private static final byte[] CLASS={24,16,0,1,0,0,(byte)220,0,6,7,43,18,0,4,1,1,23,0,0,0,0,0,0,0};
    private final HashMap<String,PageModel.Jpeg> images=new HashMap<>();
    private final DocumentBudget budget;
    private ByteArrayOutputStream data;
    private String name;
    private boolean closed;

    JpegResources(DocumentBudget budget) { this.budget=budget; }

    static boolean descriptor(byte[] b,int at) {
        if (at+CLASS.length>b.length) return false;
        for (int i=0;i<CLASS.length;i++) if (b[at+i]!=CLASS[i]) return false;
        return true;
    }

    boolean accept(StructuredField f,String key) throws IOException {
        if (name==null && f.identifier()!=0xd3a8ce) return false;
        byte[] b=f.body();
        if (name==null) {
            if (f.identifier()!=0xd3a8ce || b.length!=44 || b[8]!=0 || b[9]!=0 || b[10]!=10 || b[11]!=0x21
                    || b[12]!=(byte)0x92 || !descriptor(b,20))
                return false;
            if (images.containsKey(key)) throw new IOException("Duplicate JPEG resource");
            name=key;
            closed=false;
            return true;
        }
        switch (f.identifier()) {
            case 0xd3a892 -> {
                if (data!=null || b.length!=32 || !descriptor(b,8)) throw new IOException("Invalid JPEG container");
                container=Arrays.copyOf(b,8);
                data=new ByteArrayOutputStream();
            }
            case 0xd3ee92 -> {
                if (data==null || closed) throw new IOException("Unexpected JPEG data");
                budget.reserveEncodedBytes(b.length);
                data.write(b,0,b.length);
            }
            case 0xd3a992 -> {
                if (data==null || closed || !Arrays.equals(container,b)) throw new IOException("Invalid JPEG end");
                closed=true;
            }
            case 0xd3a9ce -> {
                if (!closed || !name.equals(key)) throw new IOException("Incomplete JPEG resource");
                images.put(name,read(data.toByteArray()));
                data=null;
                name=null;
            }
            default -> throw new IOException("Unexpected JPEG field");
        }
        return true;
    }

    private byte[] container;

    private PageModel.Jpeg read(byte[] b) throws IOException {
        if (b.length<12 || u16(b,0)!=0xffd8 || u16(b,b.length-2)!=0xffd9)
            throw new IOException("Invalid JPEG envelope");
        int w=0,h=0;
        for (int p=2;p+4<=b.length;) {
            if ((b[p++]&255)!=255) break;
            while (p<b.length && b[p]==-1) p++;
            if (p+3>b.length) break;
            int marker=b[p++]&255,n=u16(b,p);
            if (n<2 || p+n>b.length) break;
            if (marker==0xda && w>0 && h>0 && n>=6) {
                budget.reserveRaster(w,h);
                return new PageModel.Jpeg(w,h,b);
            }
            if (marker>=0xc0 && marker<=0xcf && marker!=0xc4) {
                if (w!=0 || marker!=0xc0 && marker!=0xc2 || n<11 || b[p+2]!=8) break;
                h=u16(b,p+3); w=u16(b,p+5);
                if (w==0 || h==0 || (long)w*h>16_000_000) break;
            }
            p+=n;
        }
        throw new IOException("Invalid or unsupported JPEG frame");
    }

    PageModel.Positioned place(ImageInclude include,DocumentBudget use) throws IOException {
        var image=images.get(include.name());
        if (image==null) throw new IOException("Missing JPEG resource");
        use.reserveEncodedBytes(image.byteCount());
        var a=include.area();
        var tx=new io.github.carstenartur.afp.model.Transform(a.width()/image.width(),0,0,
                a.height()/image.height(),a.x(),a.y());
        return new PageModel.Positioned(image,io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(tx));
    }
}
