package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaFontSelectionTest {
    @Test void switchesFontAndCodePageWithoutLosingPosition() throws IOException {
        var first = new FontResource("Serif",Charset.forName("IBM037"),12,Map.of(65,7.0));
        var second = new FontResource("Monospaced",Charset.forName("US-ASCII"),16,Map.of());
        var interpreter = new PtocaTextInterpreter(first,1,1);
        interpreter.localFonts(Map.of(2,second));
        PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,10,
                4,(byte)0xd3,0,20,3,(byte)0xdb,(byte)0xc1,
                3,(byte)0xf1,2,3,(byte)0xda,65},interpreter);
        var marks = interpreter.marks();
        assertEquals("A",marks.get(0).value());
        assertEquals("A",marks.get(1).value());
        assertEquals("Monospaced",marks.get(1).fontFamily());
        assertEquals(16.0,marks.get(1).size());
        assertEquals(17.0,marks.get(1).x());
        assertThrows(IOException.class,()->interpreter.selectFont(3));
    }
}
