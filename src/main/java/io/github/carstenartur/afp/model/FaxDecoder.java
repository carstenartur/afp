package io.github.carstenartur.afp.model;

import java.io.IOException;

public final class FaxDecoder implements RasterCodec {
    public enum Mode { GROUP3, MIXED, GROUP4 }
    private final io.github.carstenartur.document.raster.FaxDecoder decoder;

    public FaxDecoder(Mode mode) {
        decoder = new io.github.carstenartur.document.raster.FaxDecoder(
                io.github.carstenartur.document.raster.FaxDecoder.Mode.valueOf(mode.name()));
    }

    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        return new RasterPixels(width,height,decoder.decode(encoded,width,height,maxPixels));
    }
}
