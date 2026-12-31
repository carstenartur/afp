package io.github.carstenartur.afp.model;

import java.io.IOException;
import io.github.carstenartur.document.desktop.Jpeg;

/** JPEG decoding using the JDK ImageIO reader, with dimensions checked before raster decoding. */
public final class JpegRasterCodec implements RasterCodec {
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        var image=decodeImage(encoded,width,height,maxPixels);
        // IOCA grayscale carries Y directly. BufferedImage.getRGB would apply
        // a second transfer curve to the JDK's TYPE_BYTE_GRAY JPEG samples.
        if (image.getType()==java.awt.image.BufferedImage.TYPE_BYTE_GRAY) {
            var gray=image.getRaster().getSamples(0,0,width,height,0,(int[])null);
            for (int i=0;i<gray.length;i++) gray[i]=0xff000000|gray[i]*0x010101;
            return new RasterPixels(width,height,gray);
        }
        return new RasterPixels(width,height,image.getRGB(0,0,width,height,null,0,width));
    }

    /** Decode directly for Java2D without copying through an intermediate ARGB raster. */
    public java.awt.image.BufferedImage decodeImage(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        return Jpeg.image(encoded,width,height,maxPixels);
    }
}
