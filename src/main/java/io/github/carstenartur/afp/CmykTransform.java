package io.github.carstenartur.afp;

import java.io.IOException;

/** Transform four unsigned, planar CMYK channels to opaque sRGB. */
@FunctionalInterface
public interface CmykTransform {
    int[] convert(byte[][] planes,int width,int height) throws IOException;
}
