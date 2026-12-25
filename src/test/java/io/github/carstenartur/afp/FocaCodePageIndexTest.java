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
    @Test void accumulatesFieldsAndRejectsDuplicateWithoutPartialMutation() throws IOException {
        var builder = new FocaCodePageIndex.Builder();
        builder.add(group("GLYPH001", 0, 65), 10);
        var original = builder.snapshot();
        byte[] mixed = new byte[20];
        System.arraycopy(group("GLYPH002", 0, 66), 0, mixed, 0, 10);
        System.arraycopy(group("GLYPH003", 0, 65), 0, mixed, 10, 10);
        assertThrows(IOException.class, () -> builder.add(mixed, 10));
        assertEquals(original, builder.snapshot());
        builder.add(group("GLYPH002", 0, 66), 10);
        assertEquals(2, builder.snapshot().size());
        assertEquals(1, original.size());
    }
}
