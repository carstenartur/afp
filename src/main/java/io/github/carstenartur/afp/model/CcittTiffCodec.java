package io.github.carstenartur.afp.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Decodes one MSB-first CCITT strip using a minimal synthetic TIFF container. */
final class CcittTiffCodec implements RasterCodec {
    private final boolean whiteIsZero;
    private final int compression,options;
    CcittTiffCodec(boolean whiteIsZero,int compression,int options) { this.whiteIsZero=whiteIsZero; this.compression=compression; this.options=options; }
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        if(width<=0 || height<=0 || maxPixels<=0 || (long)width*height>maxPixels || encoded.length==0)
            throw new IOException("Invalid CCITT raster");
        int count=compression==3?11:10;
        int offset=8+2+12*count+4;
        if(encoded.length>Integer.MAX_VALUE-offset) throw new IOException("CCITT input too large");
        var tiff=ByteBuffer.allocate(offset+encoded.length).order(ByteOrder.LITTLE_ENDIAN);
        tiff.put((byte)'I').put((byte)'I').putShort((short)42).putInt(8).putShort((short)count);
        tag(tiff,256,4,width); tag(tiff,257,4,height); tag(tiff,258,3,1);
        tag(tiff,259,3,compression); tag(tiff,262,3,whiteIsZero?0:1); tag(tiff,266,3,1);
        tag(tiff,273,4,offset); tag(tiff,277,3,1); tag(tiff,278,4,height); tag(tiff,279,4,encoded.length);
        if(compression==3) tag(tiff,292,4,options);
        tiff.putInt(0).put(encoded);
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(tiff.array()))) {
            var readers=ImageIO.getImageReadersByFormatName("TIFF");
            if(!readers.hasNext()) throw new IOException("TIFF reader unavailable");
            var reader=readers.next();
            try {
                reader.setInput(input,true,true);
                if(reader.getWidth(0)!=width || reader.getHeight(0)!=height) throw new IOException("Unexpected TIFF geometry");
                var image=reader.read(0);
                return new RasterPixels(width,height,image.getRGB(0,0,width,height,null,0,width));
            } finally { reader.dispose(); }
        }
    }
    private static void tag(ByteBuffer b,int id,int type,int value) {
        b.putShort((short)id).putShort((short)type).putInt(1).putInt(value);
    }
}
