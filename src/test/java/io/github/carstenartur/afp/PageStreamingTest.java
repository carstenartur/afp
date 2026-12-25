package io.github.carstenartur.afp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageStreamingTest {
    @Test void deliversPagesBeforeConsumingDocument() throws IOException {
        var input = new ByteArrayInputStream(document(1000));
        int[] count = {0};
        new AfpPageReader().read(input, page -> {
            assertEquals(600.0, page.width());
            assertEquals(300.0, page.height());
            assertTrue(page.marks().isEmpty());
            if (++count[0] == 1) assertTrue(input.available() > 0);
        });
        assertEquals(1000, count[0]);
    }

    @Test void stopsReadingWhenRendererFails() throws IOException {
        var input = new ByteArrayInputStream(document(1000));
        var failure = new IOException("Renderer stopped");
        assertSame(failure, assertThrows(IOException.class,
                () -> new AfpPageReader().read(input, page -> { throw failure; })));
        assertTrue(input.available() > 0);
    }

    private static byte[] document(int pages) throws IOException {
        var out = new ByteArrayOutputStream();
        field(out, 0xd3a8a8);
        for (int i = 0; i < pages; i++) {
            field(out, 0xd3a8af);
            field(out, 0xd3a8c9);
            new StructuredField(0xd3a6af, 0, 0,
                    new byte[]{0,0,0,120,0,(byte)240,0,0,100,0,0,100,0,0,0}).write(out);
            field(out, 0xd3a9c9);
            field(out, 0xd3a9af);
        }
        field(out, 0xd3a9a8);
        return out.toByteArray();
    }

    private static void field(ByteArrayOutputStream out, int identifier) throws IOException {
        new StructuredField(identifier, 0, 0, new byte[0]).write(out);
    }
}
