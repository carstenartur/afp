package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import io.github.carstenartur.afp.model.BilevelRaster;
import io.github.carstenartur.afp.render.PageModel;

/** Bounded accumulator for an explicitly described uncompressed bilevel image. */
public final class IocaImageContent {
    private final int width,height,expected;
    private final io.github.carstenartur.afp.model.RasterLimits limits;
    private final io.github.carstenartur.afp.model.RasterCodec codec;
    private final ByteArrayOutputStream data=new ByteArrayOutputStream();
    private boolean finished;
    public IocaImageContent(int width,int height,boolean oneIsBlack,int maxPixels) throws IOException {
        this(width,height,BilevelRaster.codec(oneIsBlack),maxPixels);
    }
    IocaImageContent(int width,int height,io.github.carstenartur.afp.model.RasterCodec codec,int maxPixels) throws IOException {
        this(width,height,codec,new io.github.carstenartur.afp.model.RasterLimits(maxPixels,maxPixels),true);
    }
    IocaImageContent(int width,int height,io.github.carstenartur.afp.model.RasterCodec codec,
                     io.github.carstenartur.afp.model.RasterLimits limits,boolean exactBilevelLength) throws IOException {
        this.limits=java.util.Objects.requireNonNull(limits);
        limits.checkDimensions(width,height);
        this.width=width; this.height=height; this.codec=java.util.Objects.requireNonNull(codec);
        expected=exactBilevelLength?(int)(((long)width+7)/8*height):-1;
        if(expected>=0) limits.checkAppend(0,expected);
    }
    public void append(byte[] chunk) throws IOException {
        if(finished || (expected>=0 && chunk.length>expected-data.size())) throw new IOException("Excess or late IOCA image data");
        limits.checkAppend(data.size(),chunk.length);
        data.write(chunk,0,chunk.length);
    }
    public PageModel.Image finish(double x,double y,double pointWidth,double pointHeight) throws IOException {
        if(finished || (expected>=0 && data.size()!=expected)) throw new IOException("Incomplete or closed IOCA image");
        var pixels=codec.decode(data.toByteArray(),width,height,limits.maxPixels());
        if(pixels.width()!=width || pixels.height()!=height) throw new IOException("Unexpected decoded dimensions");
        var image=new PageModel.Image(x,y,pointWidth,pointHeight,width,height,pixels.argb());
        finished=true;
        return image;
    }
}
