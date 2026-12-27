package io.github.carstenartur.afp.model;

import java.io.IOException;

public final class FaxDecoder implements RasterCodec {
    public enum Mode { GROUP3, MIXED, GROUP4 }
    private final io.github.carstenartur.document.raster.FaxDecoder decoder;

    public FaxDecoder(Mode mode) {
        this(mode,new io.github.carstenartur.document.MemoryBudget(Long.MAX_VALUE));
    }

    public FaxDecoder(Mode mode,io.github.carstenartur.document.MemoryBudget memory) {
        decoder = new io.github.carstenartur.document.raster.FaxDecoder(
                io.github.carstenartur.document.raster.FaxDecoder.Mode.valueOf(mode.name()),memory);
    }

    @Override public RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException {
        return new RasterPixels(width,height,decoder.decode(encoded,width,height,maxPixels));
    }
}
