package io.github.carstenartur.afp;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.Charset;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.Java2DRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpTextRasterTest {
    @Test void rendersTextFromBinaryFixture() throws IOException {
        byte[] bytes = AfpFixtures.textPage(java.util.List.of(new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1,(byte)0xc2})));
        var image = new BufferedImage(612,792,BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            var font = new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of());
            new AfpPageReader(font).read(new ByteArrayInputStream(bytes),new Java2DRenderer(graphics));
        } finally { graphics.dispose(); }
        boolean ink = false;
        for (int y=30;y<50;y++) for (int x=20;x<50;x++) {
            if (image.getRGB(x,y)==Color.BLACK.getRGB()) ink = true;
        }
        assertTrue(ink,"Expected visible text near the specified baseline");
        assertEquals(0,image.getRGB(100,100));
    }
}
