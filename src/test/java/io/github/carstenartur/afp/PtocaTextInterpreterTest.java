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

    @Test void advancesUsingExplicitFontMetrics() throws IOException {
        var font = new io.github.carstenartur.afp.model.FontResource("Monospaced",
                Charset.forName("IBM037"),12,java.util.Map.of(65,7.0,66,8.0));
        var interpreter = new PtocaTextInterpreter(font,0.24,0.24);
        interpreter.absoluteInline(100);
        interpreter.absoluteBaseline(200);
        interpreter.transparentData(new byte[]{(byte)0xc1});
        interpreter.transparentData(new byte[]{(byte)0xc2});
        assertEquals(24.0,interpreter.marks().get(0).x(),1e-9);
        assertEquals(31.0,interpreter.marks().get(1).x(),1e-9);
    }

    @Test void decodesSignedRelativeInlineMovement() throws IOException {
        var font = new io.github.carstenartur.afp.model.FontResource("Monospaced",
                Charset.forName("IBM037"),12,java.util.Map.of(65,7.0));
        var interpreter = new PtocaTextInterpreter(font,0.24,0.24);
        PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,
                4,(byte)0xd3,0,100,3,(byte)0xdb,(byte)0xc1,
                4,(byte)0xc9,(byte)0xff,(byte)0xf6,3,(byte)0xda,(byte)0xc2},interpreter);
        assertEquals(24.0,interpreter.marks().get(0).x(),1e-9);
        assertEquals(28.6,interpreter.marks().get(1).x(),1e-9);
        var unknown = new PtocaTextInterpreter(font,0.24,0.24);
        assertThrows(IOException.class, () -> unknown.relativeInline(10));
    }

    @Test void decodesSignedRelativeBaselineMovement() throws IOException {
        var interpreter = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,0.24,0.5);
        PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,
                4,(byte)0xd3,0,100,4,(byte)0xd5,(byte)0xff,(byte)0xf6,
                3,(byte)0xda,(byte)0xc1},interpreter);
        assertEquals(24.0,interpreter.marks().getFirst().x(),1e-9);
        assertEquals(45.0,interpreter.marks().getFirst().y(),1e-9);
        var unknown = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
        assertThrows(IOException.class, () -> unknown.relativeBaseline(10));
    }

    @Test void rejectsImplicitAdvanceWithoutFontMetrics() throws IOException {
        var interpreter = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        interpreter.transparentData(new byte[]{(byte)0xc1});
        assertThrows(IOException.class, () -> interpreter.transparentData(new byte[]{(byte)0xc2}));
    }
}
