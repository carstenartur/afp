package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.model.ObjectArea;
import io.github.carstenartur.afp.model.RasterLimits;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/** Streaming IOCA tile assembly. Only the current tile retains compressed bands. */
final class CmykTiles {
    private record Entry(int x,int y,int width,int height,int scale) {}
    private final Map<Long,Entry> directory=new HashMap<>();
    private final boolean indexed;
    private final IocaImageSize space;
    private final RasterLimits limits;
    private final DocumentBudget budget;
    private final CmykTransform transform;
    private final BitSet covered=new BitSet();
    private int[] pixels;
    private int cols,rows,scale,x,y,width,height,count,total;
    private long previous=-1;
    private CmykTile tile;
    private Entry expected;
    private int next=0x8c;

    CmykTiles(byte[] toc,IocaImageSize space,RasterLimits limits,DocumentBudget budget,
              CmykTransform transform) throws IOException {
        this.space=space;
        this.limits=limits;
        this.budget=budget;
        this.transform=transform;
        var in=ByteBuffer.wrap(toc);
        if (toc.length<2 || (toc.length-2)%26!=0 || in.getShort()!=0)
            throw new IOException("Malformed tile directory");
        indexed=in.hasRemaining();
        long last=-1;
        while (in.hasRemaining()) {
            var entry=new Entry(in.getInt(),in.getInt(),in.getInt(),in.getInt(),in.get()&255);
            long order=position(entry.x(),entry.y());
            if (order<=last || (in.get()&255)!=0x83 || directory.put(in.getLong(),entry)!=null)
                throw new IOException("Invalid tile directory entry");
            last=order;
        }
    }

    private long position(int left,int top) throws IOException {
        if (left<0 || top<0 || left>=space.width() || top>=space.height())
            throw new IOException("Tile origin outside image");
        return (long)top*space.width()+left;
    }

    void accept(int id,byte[] body,long start) throws IOException {
        if (tile!=null) {
            if (id==0xfe9c && body.length>=3) {
                limits.checkAppend(total,body.length-3);
                total+=body.length-3;
            }
            tile.accept(id,body);
            if (tile.closed()) {
                int[] rgb=tile.pixels(transform);
                if (rgb.length!=width*height) throw new IOException("Invalid CMYK conversion size");
                if (pixels==null) pixels=rgb;
                else for (int j=0;j<height;j++) System.arraycopy(rgb,j*width,pixels,(y+j)*cols+x,width);
                tile=null;
                next=0x8c;
            }
            return;
        }
        if (id!=next) throw new IOException("Unexpected tile parameter");
        var in=ByteBuffer.wrap(body);
        if (id==0x8c) {
            if (body.length!=0 || ++count>4096) throw new IOException("Invalid or excessive tiles");
            expected=directory.remove(start);
            if (indexed && expected==null) throw new IOException("Tile offset missing from directory");
            next=0xb5;
        } else if (id==0xb5) {
            if (body.length!=8) throw new IOException("Invalid tile position");
            x=in.getInt();
            y=in.getInt();
            long order=position(x,y);
            if (!indexed && order<=previous) throw new IOException("Tiles out of order");
            previous=order;
            next=0xb6;
        } else {
            if (body.length!=8 && body.length!=9) throw new IOException("Invalid tile size");
            width=in.getInt();
            height=in.getInt();
            int resolution=in.hasRemaining()?in.get()&255:1;
            if (expected!=null && !expected.equals(new Entry(x,y,width,height,resolution)))
                throw new IOException("Tile differs from directory");
            if (resolution!=1 && resolution!=2 || (scale!=0 && scale!=resolution)
                    || (x%resolution)!=0 || (y%resolution)!=0
                    || space.width()%resolution!=0 || space.height()%resolution!=0)
                throw new IOException("Inconsistent tile resolution or alignment");
            scale=resolution;
            x/=scale;
            y/=scale;
            cols=space.width()/scale;
            rows=space.height()/scale;
            limits.checkDimensions(width,height);
            if (width>cols-x || height>rows-y || (long)width*height>1_000_000)
                throw new IOException("Invalid tile extent");
            if (pixels==null) {
                limits.checkDimensions(cols,rows);
                budget.reserveRaster(cols,rows);
                // A single full-size tile already supplies the complete output buffer.
                if (width!=cols || height!=rows) pixels=new int[cols*rows];
            }
            for (int j=0;j<height;j++) {
                int first=(y+j)*cols+x;
                // Bound work to this row even when the directory sends tiles in reverse.
                for (int k=first;k<first+width;k++) {
                    if (covered.get(k)) throw new IOException("Overlapping tiles");
                    covered.set(k);
                }
            }
            tile=new CmykTile(width,height,budget);
        }
    }

    boolean closed() {
        return pixels!=null && next==0x8c && tile==null && directory.isEmpty()
                && covered.cardinality()==pixels.length;
    }

    PageModel.Image render(ObjectArea area) throws IOException {
        if (!closed()) throw new IOException("Incomplete tile coverage");
        return new PageModel.Image(area.x(),area.y(),area.width(),area.height(),cols,rows,pixels);
    }
}
