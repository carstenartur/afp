package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageResourceTest {
    @Test void requiresControlAndIndexAndPreservesMetadata() throws IOException {
        var builder = new FocaCodePageResource.Builder();
        byte[] control = new byte[13];
        byte[] index = new byte[10];
        byte[] id = "GLYPH001".getBytes(Charset.forName("IBM500"));
        System.arraycopy(id, 0, control, 0, 8);
        System.arraycopy(id, 0, index, 0, 8);
        control[9] = 10;
        index[8] = (byte) 128;
        index[9] = 65;
        assertThrows(IOException.class, () -> builder.index(index));
        assertThrows(IOException.class, builder::finish);
        builder.control(control);
        assertThrows(IOException.class, () -> builder.control(control));
        assertThrows(IOException.class, builder::finish);
        builder.index(index);
        var resource = builder.finish();
        assertEquals("GLYPH001", resource.control().defaultGlyphId());
        assertEquals(128, resource.lookup(65).orElseThrow().usageFlags());
        assertTrue(resource.lookup(66).isEmpty());
    }
}
