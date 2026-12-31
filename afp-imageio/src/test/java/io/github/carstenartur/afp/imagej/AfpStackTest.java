// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imagej;

import static org.junit.jupiter.api.Assertions.*;

import ij.ImagePlus;
import ij.ImageStack;
import ij.process.ColorProcessor;
import ij.process.ImageProcessor;
import io.github.carstenartur.afp.AfpComposer;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.IIOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpStackTest {
    @TempDir Path temp;

    private static ColorProcessor plane(int rgb) {
        var result = new ColorProcessor(144, 72);
        result.setColor(rgb);
        result.fill();
        return result;
    }

    private static ImagePlus sample() {
        var stack = new ImageStack(144, 72);
        stack.addSlice("Red", plane(0xff0000));
        stack.addSlice("Blue", plane(0x0000ff));
        return new ImagePlus("test", stack);
    }

    private static int pixel(ImagePlus image, int slice) {
        return image.getStack().getProcessor(slice).getPixel(10, 10) & 0xffffff;
    }

    @Test void stackRoundTripAndSelection() throws IOException {
        var input = sample();
        var job = temp.resolve("stack.afp");
        AfpExporter.write(input, job, 144);
        var imported = AfpImporter.open(job, 144);
        assertEquals(2, imported.getStackSize());
        assertEquals(144, imported.getWidth());
        assertEquals(72, imported.getHeight());
        assertEquals("inch", imported.getCalibration().getUnit());
        assertEquals(1.0 / 144, imported.getCalibration().pixelWidth);
        assertEquals(1.0 / 144, imported.getCalibration().pixelHeight);
        assertEquals(0xff0000, pixel(imported, 1));
        assertEquals(0x0000ff, pixel(imported, 2));
        var selected = AfpImporter.open(job, 72, 2);
        assertEquals(1, selected.getStackSize());
        assertEquals(72, selected.getWidth());
        assertEquals(36, selected.getHeight());
        assertEquals(0x0000ff, pixel(selected, 1));
        var second = temp.resolve("one.afp");
        AfpExporter.write(imported, second, 144, 2);
        var reread = AfpImporter.open(second, 144);
        assertEquals(1, reread.getStackSize());
        assertEquals(0x0000ff, pixel(reread, 1));
        assertThrows(IIOException.class, () -> AfpImporter.open(job, 72, 3));
        assertThrows(IllegalArgumentException.class, () -> AfpImporter.open(job, 0));
    }

    @Test void heterogeneousPagesRequireExplicitSelectionAndPixelsAreBounded() throws IOException {
        var job = temp.resolve("mixed.afp");
        AfpComposer.create(job, "TEST", doc -> doc.page(72, 72).endPage().page(144, 72).endPage());
        assertThrows(IIOException.class, () -> AfpImporter.open(job, 72));
        assertEquals(144, AfpImporter.open(job, 72, 2).getWidth());
        var large = temp.resolve("large.afp");
        AfpComposer.create(large, "TEST", doc -> doc.page(600, 800).endPage().page(600, 800).endPage());
        assertThrows(IIOException.class, () -> AfpImporter.open(large, 600));
        assertThrows(IIOException.class, () -> AfpImporter.checkSize(1, 1, 4097));
    }

    @Test void noOverwriteAndFailedStackLeavesNoPartialJob() throws IOException {
        var output = temp.resolve("existing.afp");
        Files.writeString(output, "original");
        assertThrows(FileAlreadyExistsException.class, () -> AfpExporter.write(sample(), output, 72));
        assertEquals("original", Files.readString(output));
        var faulty = new ImageStack(144, 72) {
            @Override public ImageProcessor getProcessor(int n) {
                return n == 2 ? new ColorProcessor(12, 12) : super.getProcessor(n);
            }
        };
        faulty.addSlice("Good", plane(0xff0000));
        faulty.addSlice("Bad", plane(0x0000ff));
        var image = new ImagePlus("test", faulty);
        var result = temp.resolve("invalid.afp");
        assertThrows(IIOException.class, () -> AfpExporter.write(image, result, 144));
        assertThrows(IIOException.class, () -> AfpExporter.write(image, result, 144, -1));
        try (var files = Files.list(temp)) {
            assertEquals(1, files.count());
        }
    }

    @Test void virtualStackSeeksWithoutHoldingTheSourceOpen() throws IOException {
        var job = temp.resolve("stack with spaces.afp");
        AfpExporter.write(sample(), job, 144);
        var virtual = AfpImporter.open(job, 144, 0, true);
        assertTrue(virtual.getStack().isVirtual());
        assertEquals(2, virtual.getStackSize());
        assertEquals(24, virtual.getBitDepth());
        assertEquals(0x0000ff, pixel(virtual, 2));
        assertEquals(0xff0000, pixel(virtual, 1));
        assertEquals(1.0 / 144, virtual.getCalibration().pixelWidth);
        assertTrue(virtual.getInfoProperty().contains("Virtual: true"));
        assertTrue(AfpImporter.open(job, 72, 2).getInfoProperty().contains("2-2 of 2"));
        Files.writeString(job, "changed");
        assertThrows(java.io.UncheckedIOException.class, () -> pixel(virtual, 2));
    }

    @Test void nativeRasterIgnoresPageRenderResolution() throws IOException {
        var job = temp.resolve("native.afp");
        AfpExporter.write(sample(), job, 144);
        var image = AfpRasterImporter.open(job, 2, 1);
        assertEquals(144, image.getWidth());
        assertEquals(72, image.getHeight());
        assertEquals(0x0000ff, image.getBufferedImage().getRGB(10, 10) & 0xffffff);
        assertTrue(image.getInfoProperty().contains("Native pixels: 144 x 72"));
        assertThrows(IIOException.class, () -> AfpRasterImporter.open(job, 0, 1));
        assertThrows(IIOException.class, () -> AfpRasterImporter.open(job, 1, 2));
    }

    @Test void virtualStackExceedsEagerPixelBudget() throws IOException {
        var job = temp.resolve("large.afp");
        AfpComposer.create(job, "TEST", doc -> {
            for (int i = 0; i < 41; i++) doc.page(720, 720).endPage();
        });
        assertThrows(IIOException.class, () -> AfpImporter.open(job, 100));
        assertEquals(41, AfpImporter.open(job, 100, 0, true).getStackSize());
    }
}
