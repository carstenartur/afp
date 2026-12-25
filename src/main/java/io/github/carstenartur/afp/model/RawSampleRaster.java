package io.github.carstenartur.afp.model;

import java.io.IOException;

/** Row-aligned, eight-bit grayscale or interleaved RGB samples. */
public final class RawSampleRaster {
    private RawSampleRaster() {}

    public static RasterCodec codec(int components, boolean subtractive) {
        if (components != 1 && components != 3) throw new IllegalArgumentException("Invalid component count");
        return (data, width, height, maxPixels) -> {
            long count = (long) width * height;
            if (width <= 0 || height <= 0 || count > maxPixels || count * components != data.length)
                throw new IOException("Invalid raw sample raster dimensions or byte count");
            int[] argb = new int[(int) count];
            for (int i = 0, p = 0; i < argb.length; i++) {
                int r = sample(data[p++], subtractive);
                int g = components == 1 ? r : sample(data[p++], subtractive);
                int b = components == 1 ? r : sample(data[p++], subtractive);
                argb[i] = 0xff000000 | r << 16 | g << 8 | b;
            }
            return new RasterPixels(width, height, argb);
        };
    }

    private static int sample(byte value, boolean subtractive) {
        int unsigned = Byte.toUnsignedInt(value);
        return subtractive ? 255 - unsigned : unsigned;
    }
}
