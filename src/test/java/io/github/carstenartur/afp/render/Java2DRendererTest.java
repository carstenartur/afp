package io.github.carstenartur.afp.render;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Java2DRendererTest {
    @Test void drawsLineAndPreservesCallerState() {
        var image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(Color.BLUE);
            var page = new PageModel(32, 32,
                    List.of(new PageModel.Line(4, 10, 28, 10, 2, Color.RED.getRGB())));
            new Java2DRenderer(graphics).render(page);
            assertEquals(Color.RED.getRGB(), image.getRGB(16, 10));
            assertEquals(Color.BLUE, graphics.getColor());
        } finally {
            graphics.dispose();
        }
    }

    @Test void rejectsInvalidGeometry() {
        assertThrows(IllegalArgumentException.class, () -> new PageModel(Double.NaN, 10, List.of()));
    }
}
