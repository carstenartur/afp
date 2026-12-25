package io.github.carstenartur.afp;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.RasterRenderSession;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterTextQualityTest {
    @Test void allPoliciesReuseAndClearBuffer() throws IOException {
        var text = new PageModel(100, 60, List.of(
                new PageModel.Text(10.25, 30.5, "AFP", "SansSerif", 12, 0xff000000)));
        var blank = new PageModel(100, 60, List.of());
        for (var policy : RasterRenderSession.TextQuality.values()) {
            var buffers = new ArrayList<BufferedImage>();
            var session = new RasterRenderSession(6000, policy, buffers::add);
            session.render(text);
            session.render(blank);
            assertSame(buffers.get(0), buffers.get(1));
            for (int y = 0; y < 60; y++)
                for (int x = 0; x < 100; x++)
                    assertEquals(0, buffers.get(1).getRGB(x, y));
        }
    }

    @Test void rejectsNullPolicy() {
        assertThrows(NullPointerException.class, () -> new RasterRenderSession(100, null, image -> {}));
    }

    @Test void preservesDefaultConstructorOutput() throws IOException {
        var page = new PageModel(100, 60, List.of(
                new PageModel.Text(10.25, 30.5, "AFP", "SansSerif", 12, 0xff000000)));
        int[][] pixels = new int[2][];
        new RasterRenderSession(6000, image -> pixels[0] = image.getRGB(0, 0, 100, 60, null, 0, 100)).render(page);
        new RasterRenderSession(6000, RasterRenderSession.TextQuality.DEFAULT,
                image -> pixels[1] = image.getRGB(0, 0, 100, 60, null, 0, 100)).render(page);
        assertArrayEquals(pixels[0], pixels[1]);
    }
}
