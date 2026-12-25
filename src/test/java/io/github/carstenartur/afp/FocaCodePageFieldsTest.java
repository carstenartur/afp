package io.github.carstenartur.afp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageFieldsTest {
    private static StructuredField control() {
        byte[] body = new byte[13];
        System.arraycopy("GLYPH001".getBytes(Charset.forName("IBM500")), 0, body, 0, 8);
        body[9] = 10;
        return new StructuredField(0xd3a787, 0, 0, body);
    }

    private static StructuredField index(int code) {
        byte[] body = new byte[10];
        System.arraycopy("GLYPH002".getBytes(Charset.forName("IBM500")), 0, body, 0, 8);
        body[9] = (byte) code;
        return new StructuredField(0xd38c87, 0, 0, body);
    }

    private static byte[] encode(StructuredField... fields) throws IOException {
        var output = new ByteArrayOutputStream();
        for (var field : fields) field.write(output);
        return output.toByteArray();
    }

    private static FocaCodePageResource read(byte[] bytes) throws IOException {
        return FocaCodePageFields.read(new ByteArrayInputStream(bytes));
    }

    @Test void readsMultipleFramedIndexFields() throws IOException {
        var resource = read(encode(control(), index(65), index(255)));
        assertEquals(2, resource.entries().size());
        assertEquals("GLYPH002", resource.lookup(255).orElseThrow().glyphId());
    }

    @Test void rejectsInvalidSequences() throws IOException {
        assertThrows(IOException.class, () -> read(encode(index(65), control())));
        assertThrows(IOException.class, () -> read(encode(control())));
        assertThrows(IOException.class, () -> read(encode(control(), index(65), index(65))));
        assertThrows(IOException.class, () -> read(encode(control(), new StructuredField(0xd38c87, 1, 0, index(65).body()))));
        assertThrows(IOException.class, () -> read(encode(control(), index(65), new StructuredField(0xd3eeee, 0, 0, new byte[0]))));
        byte[] complete = encode(control(), index(65));
        assertThrows(IOException.class, () -> read(Arrays.copyOf(complete, complete.length - 1)));
    }
}
