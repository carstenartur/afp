package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageIndexTest {
    private static byte[] group(String id, int flags, int code) {
        byte[] result = new byte[10];
        System.arraycopy(id.getBytes(Charset.forName("IBM500")), 0, result, 0, 8);
        result[8] = (byte) flags;
        result[9] = (byte) code;
        return result;
    }

    @Test void parsesUnsignedCodesAndRetainsFlags() throws IOException {
        var entries = FocaCodePageIndex.parse(group("GLYPH001", 0x80, 255), 10);
        assertEquals(new FocaCodePageIndex.Entry("GLYPH001", 128), entries.get(255));
    }

    @Test void rejectsDuplicateCodesAndUnsupportedFormats() {
        byte[] duplicate = new byte[20];
        System.arraycopy(group("GLYPH001", 0, 65), 0, duplicate, 0, 10);
        System.arraycopy(group("GLYPH002", 0, 65), 0, duplicate, 10, 10);
        assertThrows(IOException.class, () -> FocaCodePageIndex.parse(duplicate, 10));
        assertThrows(IOException.class, () -> FocaCodePageIndex.parse(new byte[9], 10));
        assertThrows(IOException.class, () -> FocaCodePageIndex.parse(new byte[10], 254));
    }
}
