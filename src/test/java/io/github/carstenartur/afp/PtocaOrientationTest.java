package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.Charset;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.SvgRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaOrientationTest {
    @Test void preservesExplicitRotatedAxes() throws IOException {
        var interpreter = new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        interpreter.orientation(new Transform(0,1,-1,0,100,0));
        assertThrows(IOException.class, () -> interpreter.transparentData(new byte[]{(byte)0xc1}));
        interpreter.absoluteInline(10);
        interpreter.absoluteBaseline(20);
        interpreter.transparentData(new byte[]{(byte)0xc1});
        var mark = assertInstanceOf(PageModel.Positioned.class,interpreter.resolvedMarks().getFirst());
        assertEquals(new Transform.Point(80,10),mark.state().transform().apply(10,20));
        var output = new StringWriter();
        new SvgRenderer(output).render(new PageModel(100,100,interpreter.resolvedMarks()));
        assertTrue(output.toString().contains("matrix(0.0 1.0 -1.0 0.0 100.0 0.0)"));
        assertTrue(output.toString().contains(">A</text>"));
    }
}
