package io.github.carstenartur.afp;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageGeometryTest {
    @Test void decodesIndependentAxisScales() throws IOException {
        byte[] body = {0,0,0,120,0,(byte)240,0,0,100,0,0,100,0,0,0};
        var geometry = PageGeometry.read(body);
        assertEquals(6.0, geometry.inlineScale());
        assertEquals(3.0, geometry.baselineScale());
        assertEquals(600.0, geometry.width());
        assertEquals(300.0, geometry.height());
    }

    @Test void rejectsUnsupportedAndInvalidDescriptors() {
        assertThrows(IOException.class, () -> PageGeometry.read(new byte[14]));
        assertThrows(IOException.class, () -> PageGeometry.read(new byte[15]));
        byte[] body = {0,0,0,120,0,120,(byte)128,0,0,0,0,1,0,0,0};
        assertThrows(IOException.class, () -> PageGeometry.read(body));
        body[0] = 1;
        assertThrows(IOException.class, () -> PageGeometry.read(body));
    }
}
