// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.*;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.*;
import javax.imageio.stream.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WriterTest {
    static BufferedImage pattern(int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
            image.setRGB(x, y, (x * 71 & 255) << 16 | (y * 17 & 255) << 8 | (x ^ y) & 255);
        return image;
    }

    static byte[] encode(BufferedImage image, AfpImageWriteParam param) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(out)) {
            var writer = ImageIO.getImageWritersByFormatName("AFP").next();
            try {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), param);
            } finally { writer.dispose(); }
        }
        return out.toByteArray();
    }

    @Test void spiRoundTripAndTransparency() throws IOException {
        var image = new BufferedImage(34, 303, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 257, 0x80ff0000);
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "AFP", out));
        var result = ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
        assertEquals(0xffff7f7f, result.getRGB(1, 257));
        assertEquals(-1, result.getRGB(0, 0));
        AfpScanner.scan(new ByteArrayInputStream(out.toByteArray()), AfpScanner.Mode.STRICT, e -> {}, d -> fail());
    }

    @Test void sequenceRetainsDifferentSizesResolutionAndSamples() throws IOException {
        var original = pattern(77, 343);
        var out = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(out)) {
            var writer = assertInstanceOf(AfpImageWriter.class, ImageIO.getImageWritersBySuffix("afp").next());
            assertInstanceOf(AfpImageReader.class, ImageIO.getImageReader(writer)).dispose();
            writer.setOutput(stream);
            assertThrows(IllegalStateException.class, writer::endWriteSequence);
            writer.prepareWriteSequence(null);
            writer.writeToSequence(new IIOImage(original, null, null), null);
            assertTrue(out.size() > 0);
            var param = writer.getDefaultWriteParam();
            param.setDpi(600);
            param.setSourceRegion(new Rectangle(2, 4, 60, 300));
            param.setSourceSubsampling(2, 2, 1, 1);
            writer.writeToSequence(new IIOImage(original, null, null), param);
            writer.endWriteSequence();
            writer.dispose();
        }
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            var reader = assertInstanceOf(AfpImageReader.class, ImageIO.getImageReaders(in).next());
            reader.setInput(in);
            assertEquals(2, reader.getNumImages(true));
            var param = reader.getDefaultReadParam();
            param.setDpi(600);
            var selected = reader.read(1, param);
            assertEquals(30, selected.getWidth());
            assertEquals(150, selected.getHeight());
            for (int y = 0; y < 150; y++) for (int x = 0; x < 30; x++)
                assertEquals(original.getRGB(3 + 2*x, 5 + 2*y), selected.getRGB(x,y));
            var first = reader.read(0);
            assertArrayEquals(original.getRGB(0,0,77,343,null,0,77), first.getRGB(0,0,77,343,null,0,77));
            reader.dispose();
        }
    }

    static AfpImageWriteParam compression(String name) {
        var p = new AfpImageWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionType(name);
        return p;
    }

    @Test void losslessFaxAndJpegGray() throws IOException {
        var mono = new BufferedImage(117, 266, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < 266; y++) for (int x = 0; x < 117; x++)
            mono.getRaster().setSample(x,y,0, ((x / 8 + y / 16) & 1));
        var fax = compression("CCITT T.6");
        assertTrue(fax.isCompressionLossless());
        var bytes = encode(mono, fax);
        assertTrue(bytes.length < encode(mono, null).length);
        var result = ImageIO.read(new ByteArrayInputStream(bytes));
        assertArrayEquals(mono.getRGB(0,0,117,266,null,0,117), result.getRGB(0,0,117,266,null,0,117));
        var gray = new BufferedImage(20, 33, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < 33; y++) for (int x = 0; x < 20; x++) gray.getRaster().setSample(x,y,0,84);
        var jpeg = compression("JPEG");
        assertFalse(jpeg.isCompressionLossless());
        for (var p : new AfpImageWriteParam[]{null, jpeg}) {
            var read = ImageIO.read(new ByteArrayInputStream(encode(gray,p)));
            assertEquals(84, read.getRGB(12,21) & 255, p == null ? 0 : 2);
        }
        jpeg.setPixelFormat(AfpImageWriteParam.PixelFormat.CMYK);
        assertThrows(IIOException.class, () -> encode(gray, jpeg));
    }
}
