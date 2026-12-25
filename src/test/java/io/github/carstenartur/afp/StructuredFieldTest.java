package io.github.carstenartur.afp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StructuredFieldTest {
    @Test void roundTrip() throws IOException {
        byte[] expected = {0x5a, 0, 10, (byte) 0xd3, (byte) 0xa8, (byte) 0xa8, 0, 0, 0, 1, 2};
        var input = new ByteArrayInputStream(expected);
        var field = StructuredField.read(input);
        assertEquals(0xd3a8a8, field.identifier());
        assertArrayEquals(new byte[]{1, 2}, field.body());
        assertNull(StructuredField.read(input));
        var output = new ByteArrayOutputStream();
        field.write(output);
        assertArrayEquals(expected, output.toByteArray());
    }
    @Test void rejectsTruncation() {
        assertThrows(EOFException.class, () -> StructuredField.read(new ByteArrayInputStream(new byte[]{0x5a, 0})));
    }
    @Test void rejectsBadMarker() {
        assertThrows(IOException.class, () -> StructuredField.read(new ByteArrayInputStream(new byte[]{0})));
    }
}
