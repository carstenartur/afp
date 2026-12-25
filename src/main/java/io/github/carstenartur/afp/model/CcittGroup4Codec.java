package io.github.carstenartur.afp.model;
import java.io.IOException;
/** MSB-first T.6 raster codec. */
public final class CcittGroup4Codec implements RasterCodec {
    private final RasterCodec delegate;
    public CcittGroup4Codec(boolean whiteIsZero) { delegate=new CcittTiffCodec(whiteIsZero,4,0); }
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        return delegate.decode(encoded,width,height,maxPixels);
    }
}
