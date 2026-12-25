package io.github.carstenartur.afp.model;

/** Immutable straight-alpha ARGB raster, independent of placement and rendering. */
public record RasterPixels(int width,int height,int[] argb) {
    public RasterPixels {
        if(width<=0 || height<=0 || (long)width*height!=argb.length)
            throw new IllegalArgumentException("Invalid raster dimensions");
        argb=argb.clone();
    }
    @Override public int[] argb() { return argb.clone(); }
    @Override public boolean equals(Object other) {
        return other instanceof RasterPixels r && width==r.width && height==r.height
                && java.util.Arrays.equals(argb,r.argb);
    }
    @Override public int hashCode() {
        return 31*(31*width+height)+java.util.Arrays.hashCode(argb);
    }
}
