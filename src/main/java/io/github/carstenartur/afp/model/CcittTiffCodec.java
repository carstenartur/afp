package io.github.carstenartur.afp.model;

import java.io.IOException;
import io.github.carstenartur.document.desktop.CcittStrip;

/** Decodes one MSB-first CCITT strip using a minimal synthetic TIFF container. */
final class CcittTiffCodec implements RasterCodec {
    private final boolean whiteIsZero;
    private final int compression,options;
    CcittTiffCodec(boolean whiteIsZero,int compression,int options) { this.whiteIsZero=whiteIsZero; this.compression=compression; this.options=options; }
    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        var image=CcittStrip.read(encoded,width,height,maxPixels,whiteIsZero,compression,options);
        return new RasterPixels(width,height,image.getRGB(0,0,width,height,null,0,width));
    }
}
