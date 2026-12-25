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
        var bytes = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a8,0xd3a8af,0xd3a8c9})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        new StructuredField(0xd3a6af,0,0,new byte[]{0,0,0x0b,(byte)0xb8,0x0b,(byte)0xb8,0,0x09,(byte)0xf6,0,0x0c,(byte)0xe4,0,0,0}).write(bytes);
        for (int id : new int[]{0xd3a9c9,0xd3a89b})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        new StructuredField(0xd3ee9b,0,0,new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,
                4,(byte)0xd3,0,(byte)200,4,(byte)0xda,(byte)0xc1,(byte)0xc2}).write(bytes);
        for (int id : new int[]{0xd3a99b,0xd3a9af,0xd3a9a8})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        var image = new BufferedImage(612,792,BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            var font = new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of());
            new AfpPageReader(font).read(new ByteArrayInputStream(bytes.toByteArray()),new Java2DRenderer(graphics));
        } finally { graphics.dispose(); }
        boolean ink = false;
        for (int y=30;y<50;y++) for (int x=20;x<50;x++) {
            if (image.getRGB(x,y)==Color.BLACK.getRGB()) ink = true;
        }
        assertTrue(ink,"Expected visible text near the specified baseline");
        assertEquals(0,image.getRGB(100,100));
    }
}
