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
    @Test void switchesDecoderAndMetricsWithSelectedResource() throws IOException {
        var interpreter = new PtocaTextInterpreter(null, 1, 1);
        var ascii = new FontResource("SansSerif", StandardCharsets.US_ASCII, 12, Map.of(65, 7.0));
        var ebcdic = new FontResource("Serif", java.nio.charset.Charset.forName("IBM500"), 18, Map.of(65, 10.0));
        interpreter.localFonts(Map.of(1, ascii, 2, ebcdic));
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        interpreter.selectFont(1);
        interpreter.transparentData(new byte[] {65});
        interpreter.selectFont(2);
        interpreter.transparentData("A".getBytes(ebcdic.charset()));
        var second = interpreter.marks().get(1);
        assertEquals("A", second.value());
        assertEquals("Serif", second.fontFamily());
        assertEquals(18.0, second.size());
        assertEquals(17.0, second.x());
    }
}
