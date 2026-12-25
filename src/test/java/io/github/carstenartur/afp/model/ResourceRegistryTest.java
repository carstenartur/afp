package io.github.carstenartur.afp.model;

import java.nio.charset.Charset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResourceRegistryTest {
    @Test void resolvesFontAndKnownAdvances() {
        var registry = new ResourceRegistry<FontResource>(1);
        var font = new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of(65,7.0,66,8.0));
        registry.register("F1",font);
        assertSame(font,registry.require("F1"));
        assertEquals(15.0,font.advance("AB").orElseThrow());
        assertTrue(font.advance("AC").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> registry.require("missing"));
        assertThrows(IllegalArgumentException.class, () -> registry.register("F1",font));
        assertThrows(IllegalStateException.class, () -> registry.register("F2",font));
    }
}
