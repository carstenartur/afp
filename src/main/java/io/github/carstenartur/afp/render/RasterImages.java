package io.github.carstenartur.afp.render;

import java.awt.image.BufferedImage;

/** Shared raster adapter for Java2D and PNG embedding backends. */
final class RasterImages {
    private RasterImages() {}

    static BufferedImage toBufferedImage(PageModel.Image image) {
        return toBufferedImage(image.pixelWidth(), image.pixelHeight(), image.argb());
    }

    static BufferedImage toBufferedImage(int width, int height, int[] argb) {
        var raster = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        raster.setRGB(0, 0, width, height, argb, 0, width);
        return raster;
    }
}
