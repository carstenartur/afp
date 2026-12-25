package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExplicitFontSelectionTest {
    @Test void requiresSelectionBeforeText() throws IOException {
        var interpreter = new PtocaTextInterpreter(null, 1, 1);
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        byte[] bytes = "A".getBytes(StandardCharsets.US_ASCII);
        assertThrows(IOException.class, () -> interpreter.transparentData(bytes));
        assertTrue(interpreter.marks().isEmpty());
        var font = new FontResource("SansSerif", StandardCharsets.US_ASCII, 12, Map.of(65, 7.0));
        interpreter.localFonts(Map.of(1, font));
        assertThrows(IOException.class, () -> interpreter.selectFont(2));
        interpreter.selectFont(1);
        interpreter.transparentData(bytes);
        assertEquals("A", interpreter.marks().getFirst().value());
        assertEquals(12.0, interpreter.marks().getFirst().size());
    }
}
