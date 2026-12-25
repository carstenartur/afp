package io.github.carstenartur.afp.render;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterRenderSessionTest {
    @Test void reusesClearsAndResizes() throws IOException {
        var images = new ArrayList<BufferedImage>();
        var snapshots = new ArrayList<int[]>();
        var session = new RasterRenderSession(1000, image -> {
            images.add(image);
            snapshots.add(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
        });
        var marked = new PageModel(20, 20, List.of(new PageModel.Line(1, 1, 15, 15, 2, 0xff000000)));
        var empty = new PageModel(20, 20, List.of());
        session.render(marked);
        session.render(empty);
        session.render(new PageModel(10, 10, List.of()));
        assertSame(images.get(0), images.get(1));
        assertNotSame(images.get(1), images.get(2));
        assertTrue(java.util.Arrays.stream(snapshots.get(0)).anyMatch(p -> p != 0));
        assertArrayEquals(new int[400], snapshots.get(1));
        assertArrayEquals(new int[100], snapshots.get(2));
    }

    @Test void rejectsOversizedPageBeforeDelivery() {
        var session = new RasterRenderSession(100, image -> fail("Unexpected delivery"));
        assertThrows(IOException.class, () -> session.render(new PageModel(11, 10, List.of())));
        assertThrows(IllegalArgumentException.class, () -> new RasterRenderSession(0, image -> {}));
    }

    @Test void recoversAfterReceiverFailureAndRejectsReentry() throws IOException {
        var page = new PageModel(10, 10, List.of());
        var holder = new RasterRenderSession[1];
        var calls = new int[1];
        holder[0] = new RasterRenderSession(100, image -> {
            assertThrows(IOException.class, () -> holder[0].render(page));
            if (++calls[0] == 1) throw new IOException("receiver failed");
        });
        assertThrows(IOException.class, () -> holder[0].render(page));
        holder[0].render(page);
        assertEquals(2, calls[0]);
    }
}
