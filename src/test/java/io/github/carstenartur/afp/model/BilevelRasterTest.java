package io.github.carstenartur.afp.model;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BilevelRasterTest {
    @Test void decodesOddWidthAndRowPadding() throws IOException {
        var image=BilevelRaster.decode(new byte[]{(byte)0x80,(byte)0xff,0,(byte)0x80},
                9,2,true,0,0,9,2,100);
        int[] p=image.argb();
        assertEquals(0xff000000,p[0]);
        assertEquals(0xffffffff,p[1]);
        assertEquals(0xff000000,p[8]);
        assertEquals(0xffffffff,p[9]);
        assertEquals(0xff000000,p[17]);
    }
    @Test void rejectsBadLengthAndExcessiveDimensions() {
        assertThrows(IOException.class,()->BilevelRaster.decode(new byte[1],9,2,true,0,0,9,2,100));
        assertThrows(IOException.class,()->BilevelRaster.decode(new byte[0],100000,100000,true,0,0,1,1,100));
    }
}
