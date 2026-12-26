package io.github.carstenartur.afp.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** JPEG decoding using the JDK ImageIO reader, with dimensions checked before raster decoding. */
public final class JpegRasterCodec implements RasterCodec {
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        var image=decodeImage(encoded,width,height,maxPixels);
        return new RasterPixels(width,height,image.getRGB(0,0,width,height,null,0,width));
    }

    /** Decode directly for Java2D without copying through an intermediate ARGB raster. */
    public java.awt.image.BufferedImage decodeImage(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        if(width<=0 || height<=0 || maxPixels<=0 || (long)width*height>maxPixels)
            throw new IOException("Invalid JPEG dimensions");
        if(encoded.length<2 || encoded[0]!=(byte)0xff || encoded[1]!=(byte)0xd8)
            throw new IOException("Missing JPEG signature");
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(encoded))) {
            var readers=ImageIO.getImageReadersByFormatName("JPEG");
            if(!readers.hasNext()) throw new IOException("JPEG reader unavailable");
            var reader=readers.next();
            try {
                reader.setInput(input,true,true);
                if(reader.getWidth(0)!=width || reader.getHeight(0)!=height)
                    throw new IOException("JPEG dimensions do not match descriptor");
                var image=reader.read(0);
                if(image.getWidth()!=width || image.getHeight()!=height)
                    throw new IOException("Unexpected decoded JPEG dimensions");
                return image;
            } finally { reader.dispose(); }
        }
    }
}
