package io.github.carstenartur.afp.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterImagesTest {
    @Test
    void preservesStraightAlphaPixels() {
        int[] pixels = {0xff123456, 0x80123456, 0x00123456, 0xffffffff};
        var image = new PageModel.Image(0, 0, 2, 2, 2, 2, pixels);
        assertSame(image,image.placed(0,0,2,2));
        var moved=image.placed(1,2,3,4);
        assertEquals(3,moved.width());
        assertArrayEquals(pixels,moved.argb());
        var raster = RasterImages.toBufferedImage(image);
        assertArrayEquals(pixels, raster.getRGB(0, 0, 2, 2, null, 0, 2));
        raster.setRGB(0, 0, 0);
        assertArrayEquals(pixels, image.argb());
    }
}
