package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.util.List;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.SvgRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaTextInterpreterTest {
    @Test void decodesExplicitEbcdicTextAndRendersPosition() throws IOException {
        var interpreter = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,0.24,0.24);
        PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,
                4,(byte)0xd3,0,(byte)200,4,(byte)0xda,(byte)0xc1,(byte)0xc2},interpreter);
        var text = interpreter.marks().getFirst();
        assertEquals("AB",text.value());
        assertEquals(24.0,text.x(),1e-9);
        assertEquals(48.0,text.y(),1e-9);
        var output = new StringWriter();
        new SvgRenderer(output).render(new PageModel(612,792,List.of(text)));
        assertTrue(output.toString().contains(">AB</text>"));
    }

    @Test void rejectsImplicitAdvanceWithoutFontMetrics() throws IOException {
        var interpreter = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        interpreter.transparentData(new byte[]{(byte)0xc1});
        assertThrows(IOException.class, () -> interpreter.transparentData(new byte[]{(byte)0xc2}));
    }
}
