package io.github.carstenartur.afp.render;

import java.awt.image.BufferedImage;
import java.io.StringWriter;
import java.io.IOException;
import java.util.List;
import io.github.carstenartur.afp.model.GraphicsState;
import io.github.carstenartur.afp.model.Transform;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterStateTest {
    @Test void clipsTranslatedRasterAndEmbedsPng() throws IOException {
        int[] pixels = {0xffff0000};
        var image = new PageModel.Image(0,0,10,10,1,1,pixels);
        pixels[0] = 0;
        var state = GraphicsState.INITIAL.clip(List.of(new PageModel.Move(0,0),
                new PageModel.To(8,0), new PageModel.To(8,12), new PageModel.To(0,12),
                new PageModel.Close())).concatenate(new Transform(1,0,0,1,4,0));
        var page = new PageModel(20,20,List.of(new PageModel.Positioned(image,state)));
        var target = new BufferedImage(20,20,BufferedImage.TYPE_INT_ARGB);
        var graphics = target.createGraphics();
        try { new Java2DRenderer(graphics).render(page); } finally { graphics.dispose(); }
        assertEquals(0xffff0000,target.getRGB(5,5));
        assertEquals(0,target.getRGB(2,5));
        assertEquals(0,target.getRGB(9,5));
        var writer = new StringWriter();
        new SvgRenderer(writer).render(page);
        assertTrue(writer.toString().contains("data:image/png;base64,"));
        assertTrue(writer.toString().contains("matrix(1.0 0.0 0.0 1.0 4.0 0.0)"));
        assertTrue(writer.toString().contains("clip-path="));
    }
}
