package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageControlTest {
    @Test void parsesMetadataWithoutApplyingFallback() throws IOException {
        byte[] body = new byte[13];
        System.arraycopy("GLYPH001".getBytes(Charset.forName("IBM500")), 0, body, 0, 8);
        body[8] = (byte) 128;
        body[9] = 10;
        body[11] = (byte) 255;
        body[12] = 64;
        assertEquals(new FocaCodePageControl("GLYPH001", 128, 10, 0, 255, 64),
                FocaCodePageControl.parse(body));
        body[9]=11;
        assertEquals(11,FocaCodePageControl.parse(body).groupLength());
        for (int format : new int[] {9, 12, 254, 255}) {
            body[9] = (byte) format;
            assertThrows(IOException.class, () -> FocaCodePageControl.parse(body));
        }
        assertThrows(IOException.class, () -> FocaCodePageControl.parse(new byte[12]));
    }
}
