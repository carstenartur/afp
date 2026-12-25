package io.github.carstenartur.afp.model;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RasterPixelsTest {
    @Test void ownsPixelStorageAndComparesByValue() {
        int[] pixels={1,2};
        var raster=new RasterPixels(2,1,pixels);
        pixels[0]=3;
        raster.argb()[1]=4;
        assertArrayEquals(new int[]{1,2},raster.argb());
        assertEquals(new RasterPixels(2,1,new int[]{1,2}),raster);
        assertThrows(IllegalArgumentException.class,()->new RasterPixels(3,1,pixels));
    }
}
