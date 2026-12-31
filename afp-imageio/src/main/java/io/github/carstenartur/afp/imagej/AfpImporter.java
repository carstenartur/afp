// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imagej;

import ij.IJ;
import ij.ImagePlus;
import ij.ImageStack;
import ij.gui.GenericDialog;
import ij.io.OpenDialog;
import ij.plugin.PlugIn;
import ij.process.ColorProcessor;
import io.github.carstenartur.afp.imageio.AfpImageReaderSpi;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.IIOException;
import javax.imageio.stream.FileImageInputStream;

/** Optional ImageJ 1.x / Fiji importer. Only the AFP provider is used. */
public final class AfpImporter implements PlugIn {
    @Override public void run(String arg) {
        String path = new OpenDialog("Open AFP print job", arg).getPath();
        if (path == null) return;
        try {
            var dialog = new GenericDialog("AFP print job");
            dialog.addNumericField("Resolution (dpi)", 72, 0);
            dialog.addNumericField("Page (0 for all)", 0, 0);
            dialog.addMessage("All pages must have the same size. Maximum 40 million pixels per import.");
            dialog.showDialog();
            if (dialog.wasCanceled()) return;
            open(Path.of(path), integer(dialog.getNextNumber()), integer(dialog.getNextNumber())).show();
        } catch (IOException | IllegalArgumentException ex) {
            IJ.handleException(ex);
        }
    }

    static int integer(double value) {
        if (value != (int) value) throw new IllegalArgumentException("Expected a whole number");
        return (int) value;
    }

    static void checkSize(int width, int height, int pages) throws IIOException {
        if (width < 1 || height < 1 || width > 16384 || height > 16384
                || pages < 1 || pages > 4096 || (long) width * height * pages > 40_000_000)
            throw new IIOException("ImageJ stack limit. Select one page or reduce resolution.");
    }

    /** Import all pages as a calibrated RGB stack. */
    public static ImagePlus open(Path path, int dpi) throws IOException {
        return open(path, dpi, 0);
    }

    /** Choose one page by one-based ordinal, or zero for all pages. */
    public static ImagePlus open(Path path, int dpi, int page) throws IOException {
        var reader = new AfpImageReaderSpi().createReaderInstance(null);
        try (var stream = new FileImageInputStream(path.toFile())) {
            var param = reader.getDefaultReadParam();
            param.setDpi(dpi);
            reader.setInput(stream);
            int total = reader.getNumImages(true);
            if (total == 0 || page < 0 || page > total) throw new IIOException("Invalid AFP page selection");
            int first = page == 0 ? 0 : page - 1;
            int count = page == 0 ? total : 1;
            var bounds = reader.getImageMetadata(first);
            int w = PrintRaster.pixels(bounds.widthPt(), dpi);
            int h = PrintRaster.pixels(bounds.heightPt(), dpi);
            checkSize(w, h, count);
            // Reject mixed media before retaining even the first page.
            for (int i = first + 1; i < first + count; i++) {
                var next = reader.getImageMetadata(i);
                if (Double.compare(next.widthPt(), bounds.widthPt()) != 0
                        || Double.compare(next.heightPt(), bounds.heightPt()) != 0)
                    throw new IIOException("Mixed AFP page sizes. Select a single page.");
            }
            var stack = new ImageStack(w, h);
            for (int i = first; i < first + count; i++) {
                // PrintRaster renders onto white. Reuse this new packed ARGB surface in ImageJ.
                var image = reader.read(i, param);
                int[] rgb = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
                stack.addSlice("Page " + (i + 1), new ColorProcessor(w, h, rgb));
            }
            var result = new ImagePlus(path.getFileName().toString(), stack);
            var calibration = result.getCalibration();
            calibration.setUnit("inch");
            calibration.pixelWidth = calibration.pixelHeight = 1.0 / dpi;
            return result;
        } finally {
            reader.dispose();
        }
    }
}
