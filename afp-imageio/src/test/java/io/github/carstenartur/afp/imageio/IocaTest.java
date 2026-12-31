// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.StructuredField;
import java.io.*;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IocaTest {
    static byte[] image(String params) throws IOException {
        var out = new ByteArrayOutputStream();
        new StructuredField(0xd3a8fb, 0, 0, new byte[0]).write(out);
        new StructuredField(0xd3eefb, 0, 0, HexFormat.of().parseHex(
                "70009101ff940900096009600002000195020301" + params + "93007100")).write(out);
        new StructuredField(0xd3a9fb, 0, 0, new byte[0]).write(out);
        return out.toByteArray();
    }

    @Test void decodeNativePixelsAndRejectTrailingData() throws IOException {
        var gray = image("960108fe9200024080");
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(gray))) {
            var reader = assertInstanceOf(AfpImageReader.class, ImageIO.getImageReaders(in).next());
            assertEquals("IOCA", reader.getFormatName());
            reader.setInput(in);
            assertEquals(2, reader.getWidth(0));
            assertEquals(1, reader.getHeight(0));
            assertEquals(0xff404040, reader.readIocaImage().pixel(0));
            assertEquals(0xff808080, reader.read(0).getRGB(1, 0));
            reader.dispose();
        }
        var rgb = image("9601189b080001000000080808fe920006ff00000000ff");
        assertEquals(0xff0000ff, ImageIO.read(new ByteArrayInputStream(rgb)).getRGB(1, 0));
        var mono = image("960101fe92000180");
        assertEquals(0xff000000, ImageIO.read(new ByteArrayInputStream(mono)).getRGB(0, 0));
        assertThrows(IOException.class, () -> ImageIO.read(new SequenceInputStream(
                new ByteArrayInputStream(mono), new ByteArrayInputStream(rgb))));
    }
}
