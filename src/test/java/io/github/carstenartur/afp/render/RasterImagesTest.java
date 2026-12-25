package io.github.carstenartur.afp.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterImagesTest {
    @Test
    @SuppressWarnings("deprecation")
    void preservesStraightAlphaPixelsAndLegacyConversion() {
        int[] pixels = {0xff123456, 0x80123456, 0x00123456, 0xffffffff};
        var image = new PageModel.Image(0, 0, 2, 2, 2, 2, pixels);
        var raster = RasterImages.toBufferedImage(image);
        assertArrayEquals(pixels, raster.getRGB(0, 0, 2, 2, null, 0, 2));
        assertArrayEquals(pixels, image.toBufferedImage().getRGB(0, 0, 2, 2, null, 0, 2));
        raster.setRGB(0, 0, 0);
        assertArrayEquals(pixels, image.argb());
    }
}
