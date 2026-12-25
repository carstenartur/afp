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

    @Test void allEightAxisPairsKeepCurrentPositionWithoutMirroringGlyphs() throws IOException {
        for (int i=0;i<21600;i+=5400) for (int delta:new int[]{5400,16200}) {
            var text=new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
            text.dimensions(200,100);
            text.absoluteInline(17);
            text.absoluteBaseline(32);
            text.textOrientation(i,(i+delta)%21600);
            text.transparentData(new byte[]{(byte)0xc1});
            var mark=text.resolvedMarks().getFirst();
            var transform=Transform.IDENTITY;
            if (mark instanceof PageModel.Positioned positioned) {
                transform=positioned.state().transform();
                mark=positioned.mark();
            }
            var glyph=assertInstanceOf(PageModel.Text.class,mark);
            assertEquals(new Transform.Point(17,32),transform.apply(glyph.x(),glyph.y()));
            assertEquals(1,transform.a()*transform.d()-transform.b()*transform.c());
        }
    }

    @Test void rotatesAboutPivotAndRejectsFractionalSto() throws IOException {
        var text=new PtocaTextInterpreter(Charset.forName("IBM037"),"Monospaced",12,1,1);
        text.dimensions(100,100);
        assertThrows(IOException.class,()->text.textOrientation(2700,8100));
        text.rotation(30,10,20);
        text.absoluteInline(20);
        text.absoluteBaseline(20);
        text.transparentData(new byte[]{(byte)0xc1});
        var mark=assertInstanceOf(PageModel.Positioned.class,text.resolvedMarks().getFirst());
        var point=mark.state().transform().apply(20,20);
        assertEquals(10+5*Math.sqrt(3),point.x(),1e-10);
        assertEquals(25,point.y(),1e-10);
        assertThrows(IllegalArgumentException.class,()->Transform.rotation(Double.NaN,0,0));
    }
}
