package io.github.carstenartur.afp.render;

import java.awt.image.BufferedImage;

/** Shared raster adapter for Java2D and PNG embedding backends. */
public final class RasterImages {
    private RasterImages() {}

    static byte[] png(PageModel.Image image) throws java.io.IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        if (!javax.imageio.ImageIO.write(toBufferedImage(image), "png", bytes))
            throw new java.io.IOException("PNG writer unavailable");
        return bytes.toByteArray();
    }

    public static BufferedImage toBufferedImage(PageModel.Image image) {
        var raster=new BufferedImage(image.pixelWidth(),image.pixelHeight(),BufferedImage.TYPE_INT_ARGB);
        var buffer=(java.awt.image.DataBufferInt)raster.getRaster().getDataBuffer();
        image.copyPixelsTo(buffer.getData());
        return raster;
    }

    static BufferedImage toBufferedImage(int width, int height, int[] argb) {
        var raster = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        raster.setRGB(0, 0, width, height, argb, 0, width);
        return raster;
    }
}
