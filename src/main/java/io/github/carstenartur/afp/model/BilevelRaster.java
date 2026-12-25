package io.github.carstenartur.afp.model;

import java.io.IOException;
import java.util.Objects;
import io.github.carstenartur.afp.render.PageModel;

/** Uncompressed, row-aligned, MSB-first bilevel raster decoding. */
public final class BilevelRaster {
    private BilevelRaster() {}
    public static PageModel.Image decode(byte[] data,int width,int height,
            boolean oneIsBlack,double x,double y,double pointWidth,double pointHeight,int maxPixels) throws IOException {
        var pixels=codec(oneIsBlack).decode(data,width,height,maxPixels);
        return new PageModel.Image(x,y,pointWidth,pointHeight,width,height,pixels.argb());
    }
    public static RasterCodec codec(boolean oneIsBlack) {
        return (data,width,height,maxPixels)->decodePixels(data,width,height,oneIsBlack,maxPixels);
    }
    private static RasterPixels decodePixels(byte[] data,int width,int height,boolean oneIsBlack,int maxPixels) throws IOException {
        Objects.requireNonNull(data);
        long pixels=(long)width*height;
        if (width<=0 || height<=0 || maxPixels<=0 || pixels>maxPixels)
            throw new IOException("Invalid or excessive raster dimensions");
        long stride=((long)width+7)/8;
        if (stride*height!=data.length) throw new IOException("Invalid raster byte count");
        int[] argb=new int[(int)pixels];
        for (int row=0;row<height;row++) {
            for (int col=0;col<width;col++) {
                boolean one=(data[(int)(row*stride+col/8)] & (0x80 >>> (col%8)))!=0;
                argb[row*width+col]=one==oneIsBlack?0xff000000:0xffffffff;
            }
        }
        return new RasterPixels(width,height,argb);
    }
}
