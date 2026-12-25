package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import io.github.carstenartur.afp.model.BilevelRaster;
import io.github.carstenartur.afp.render.PageModel;

/** Bounded accumulator for an explicitly described uncompressed bilevel image. */
public final class IocaImageContent {
    private final int width,height,maxPixels,expected;
    private final io.github.carstenartur.afp.model.RasterCodec codec;
    private final ByteArrayOutputStream data=new ByteArrayOutputStream();
    private boolean finished;
    public IocaImageContent(int width,int height,boolean oneIsBlack,int maxPixels) throws IOException {
        this(width,height,BilevelRaster.codec(oneIsBlack),maxPixels);
    }
    IocaImageContent(int width,int height,io.github.carstenartur.afp.model.RasterCodec codec,int maxPixels) throws IOException {
        if(width<=0 || height<=0 || maxPixels<=0 || (long)width*height>maxPixels)
            throw new IOException("Invalid IOCA image dimensions");
        this.width=width; this.height=height; this.codec=java.util.Objects.requireNonNull(codec); this.maxPixels=maxPixels;
        expected=(int)(((long)width+7)/8*height);
    }
    public void append(byte[] chunk) throws IOException {
        if(finished || chunk.length>expected-data.size()) throw new IOException("Excess or late IOCA image data");
        data.writeBytes(chunk);
    }
    public PageModel.Image finish(double x,double y,double pointWidth,double pointHeight) throws IOException {
        if(finished || data.size()!=expected) throw new IOException("Incomplete or closed IOCA image");
        var pixels=codec.decode(data.toByteArray(),width,height,maxPixels);
        if(pixels.width()!=width || pixels.height()!=height) throw new IOException("Unexpected decoded dimensions");
        var image=new PageModel.Image(x,y,pointWidth,pointHeight,width,height,pixels.argb());
        finished=true;
        return image;
    }
}
