package io.github.carstenartur.afp.model;

import java.io.IOException;

/** Decodes bounded raster data without knowledge of document formats or page geometry. */
@FunctionalInterface
public interface RasterCodec {
    RasterPixels decode(byte[] encoded,int width,int height,int maxPixels) throws IOException;
}
