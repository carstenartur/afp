package io.github.carstenartur.afp.model;
import java.io.IOException;
/** MSB-first T.4 strip with explicit two-dimensional and EOL alignment options. */
public final class CcittGroup3Codec implements RasterCodec {
    private final RasterCodec delegate;
    public CcittGroup3Codec(boolean whiteIsZero,boolean twoDimensional,boolean alignedEol) {
        delegate=new CcittTiffCodec(whiteIsZero,3,(twoDimensional?1:0)|(alignedEol?4:0));
    }
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        return delegate.decode(encoded,width,height,maxPixels);
    }
}
