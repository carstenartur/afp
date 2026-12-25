package io.github.carstenartur.afp.model;

import java.io.IOException;

/** Independent limits for encoded input and decoded raster size. */
public record RasterLimits(int maxEncodedBytes,int maxPixels) {
    public RasterLimits {
        if(maxEncodedBytes<=0 || maxPixels<=0) throw new IllegalArgumentException("Invalid raster limits");
    }
    public void checkDimensions(int width,int height) throws IOException {
        if(width<=0 || height<=0 || (long)width*height>maxPixels)
            throw new IOException("Invalid or excessive raster dimensions");
    }
    public void checkAppend(int current,int additional) throws IOException {
        if(current<0 || additional<0 || (long)current+additional>maxEncodedBytes)
            throw new IOException("Encoded raster byte limit exceeded");
    }
}
