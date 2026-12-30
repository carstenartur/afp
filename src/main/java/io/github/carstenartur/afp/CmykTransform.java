package io.github.carstenartur.afp;

import java.io.IOException;

/** Transform four unsigned, planar CMYK channels to opaque sRGB. */
@FunctionalInterface
public interface CmykTransform {
    default io.github.carstenartur.document.Page.CmykProfile sourceProfile() { return null; }
    int[] convert(byte[][] planes,int width,int height) throws IOException;
}
