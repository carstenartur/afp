// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.AfpComposer;
import io.github.carstenartur.afp.StructuredField;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReaderTest {
    @TempDir Path temp;

    private Path create() throws IOException {
        var file = temp.resolve("letters.afp");
        AfpComposer.create(file, "LETTERS", job -> job.beginGroup("A")
                .page(72, 36).text(10, 20, "One").endPage().endGroup()
                .beginGroup("B").page(36, 54).rule(0, 0, 18, 12).endPage().endGroup());
        return file;
    }

    @Test void spiIndexesAndSeeksFromNonzeroOffset() throws IOException {
        var file = create();
        assertEquals(72, ImageIO.read(file.toFile()).getWidth());
        var bytes = new ByteArrayOutputStream();
        bytes.write(11);
        Files.copy(file, bytes);
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            in.seek(1);
            var reader = assertInstanceOf(AfpImageReader.class, ImageIO.getImageReaders(in).next());
            assertEquals(1, in.getStreamPosition());
            reader.setInput(in);
            assertEquals(-1, reader.getNumImages(false));
            assertEquals(2, reader.getNumImages(true));
            var param = reader.getDefaultReadParam();
            param.setDpi(144);
            param.setSourceRegion(new Rectangle(0,0,64,80));
            param.setSourceSubsampling(2, 4, 1, 0);
            param.setDestinationOffset(new Point(2, 1));
            var image = reader.read(1, param);
            assertEquals(34, image.getWidth());
            assertEquals(21, image.getHeight());
            assertEquals(0xff000000, image.getRGB(3, 2));
            assertEquals(0xffffffff, image.getRGB(31, 12));
            assertEquals(36, reader.read(0).getHeight());
            assertThrows(IndexOutOfBoundsException.class, () -> reader.read(2));
            reader.reset();
            in.seek(1);
            reader.setInput(in, true);
            assertThrows(IllegalStateException.class, () -> reader.getNumImages(true));
            assertEquals(54, reader.read(1).getHeight());
            assertThrows(IndexOutOfBoundsException.class, () -> reader.read(0));
            reader.dispose();
            in.seek(0);
            assertEquals(11, in.read());
        }
    }

    @Test void detectionIsBoundedAndReversible() throws IOException {
        for (byte[] bytes : new byte[][]{{}, {0x5a}, {0x5a,0,20,(byte)0xd3,(byte)0xa8,(byte)0xa8,0,0,0},
                {0x5a,0,8,(byte)0xd3,(byte)0xee,(byte)0xee,0,0,0}}) {
            try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                assertFalse(new AfpImageReaderSpi().canDecodeInput(in));
                assertEquals(0, in.getStreamPosition());
            }
        }
    }

    @Test void wrappedResourcesSeparatedByNotesAreReplayedWithoutTheGap() throws IOException {
        var bytes = new ByteArrayOutputStream();
        new StructuredField(0xd3a8a5,0,0,new byte[0]).write(bytes);
        for (byte name : new byte[]{(byte)0xc1, (byte)0xc2}) {
            byte[] group = new byte[8];
            java.util.Arrays.fill(group, name);
            new StructuredField(0xd3a8c6,0,0,group).write(bytes);
            new StructuredField(0xd3a9c6,0,0,group).write(bytes);
            new StructuredField(0xd3eeee,0,0,new byte[]{5,6,7}).write(bytes);
        }
        Files.copy(create(), bytes);
        new StructuredField(0xd3a9a5,0,0,new byte[0]).write(bytes);
        var image = ImageIO.read(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(72, image.getWidth());
    }
}
