package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageFontResourcesTest {
    @Test void mappingsArePageLocalAndSnapshotsImmutable() throws IOException {
        var font = new FontResource("Serif", StandardCharsets.UTF_8, 12, Map.of());
        var first = new PageFontResources(Map.of(), Map.of("FONT", font));
        var second = new PageFontResources(Map.of(), Map.of("FONT", font));
        var before = first.snapshot();
        first.map(mapping(1));
        assertEquals(Map.of(1, font), first.snapshot());
        assertTrue(before.isEmpty());
        assertTrue(second.snapshot().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> first.snapshot().clear());
        assertThrows(IOException.class, () -> first.map(mapping(1)));
        assertThrows(IOException.class, () -> new PageFontResources(Map.of(), Map.of()).map(mapping(1)));
    }

    private static byte[] mapping(int id) {
        byte[] body = {0,18,12,2,(byte)0x84,0,0,0,0,0,0,0,0,0,4,0x24,5,(byte)id};
        System.arraycopy("FONT    ".getBytes(Charset.forName("IBM037")), 0, body, 6, 8);
        return body;
    }
}
