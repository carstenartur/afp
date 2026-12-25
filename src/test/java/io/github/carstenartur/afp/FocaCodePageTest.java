package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FocaCodePage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageTest {
    @Test void preservesCustomMappingsAndUnsignedCodes() throws IOException {
        var entries = new HashMap<>(Map.of(0, "GLYPH001", 255, "GLYPH002"));
        var page = new FocaCodePage(entries);
        entries.clear();
        assertEquals(List.of("GLYPH002", "GLYPH001"), page.decode(new byte[] {(byte) 255, 0}));
        assertTrue(page.glyph(1).isEmpty());
        assertThrows(IOException.class, () -> page.decode(new byte[] {0, 1}));
    }

    @Test void rejectsInvalidEntries() {
        assertThrows(IllegalArgumentException.class, () -> new FocaCodePage(Map.of(256, "GLYPH001")));
        assertThrows(IllegalArgumentException.class, () -> new FocaCodePage(Map.of(0, "")));
        assertThrows(IllegalArgumentException.class, () -> new FocaCodePage(Map.of(0, "123456789")));
    }
}
