package io.github.carstenartur.afp.render;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.StringWriter;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VectorPathTest {
    @Test void rendersSamePathThroughBothBackends() throws IOException {
        var path = new PageModel.Path(List.of(new PageModel.Move(4,4),
                new PageModel.To(28,4), new PageModel.Quad(30,16,28,28),
                new PageModel.Cubic(20,30,10,30,4,28), new PageModel.Close()),
                Color.RED.getRGB(), null, 1);
        var page = new PageModel(32,32,List.of(path));
        var image = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try { new Java2DRenderer(graphics).render(page); } finally { graphics.dispose(); }
        assertEquals(Color.RED.getRGB(), image.getRGB(16,16));
        assertEquals(0, image.getRGB(0,0));
        var output = new StringWriter();
        new SvgRenderer(output).render(page);
        assertTrue(output.toString().contains("Q 30.0 16.0 28.0 28.0"));
        assertTrue(output.toString().contains("C 20.0 30.0 10.0 30.0 4.0 28.0"));
        assertTrue(output.toString().contains("fill=\"#ff0000\""));
    }
    @Test void rejectsPathWithoutInitialMove() {
        assertThrows(IllegalArgumentException.class, () -> new PageModel.Path(
                List.of(new PageModel.To(1,2)), 0xff000000, null, 1));
    }
}
