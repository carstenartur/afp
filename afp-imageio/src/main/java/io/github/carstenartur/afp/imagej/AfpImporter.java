// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imagej;

import ij.IJ;
import ij.ImagePlus;
import ij.ImageStack;
import ij.VirtualStack;
import ij.process.ImageProcessor;
import io.github.carstenartur.afp.imageio.AfpImageReader.IndexedFile;
import java.io.UncheckedIOException;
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
        var chooser = new OpenDialog("Open AFP print job", arg);
        // Read the name once so ImageJ records one open option.
        String name = chooser.getFileName();
        if (name == null) return;
        Path path = Path.of(chooser.getDirectory(), name);
        try {
            var dialog = new GenericDialog("AFP print job");
            dialog.addNumericField("Resolution (dpi)", 72, 0);
            dialog.addNumericField("Page (0 for all)", 0, 0);
            dialog.addCheckbox("Virtual stack", false);
            dialog.addMessage("Equal page sizes required. Virtual mode reads pages on demand. Duplicate before editing.");
            dialog.showDialog();
            if (dialog.wasCanceled()) return;
            open(path, integer(dialog.getNextNumber()), integer(dialog.getNextNumber()),
                    dialog.getNextBoolean()).show();
        } catch (IOException | UncheckedIOException | IllegalArgumentException ex) {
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
        return open(path, dpi, page, false);
    }

    public static ImagePlus open(Path path, int dpi, int page, boolean virtual) throws IOException {
        if (virtual && page == 0) return virtualJob(path, dpi);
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
            return calibrated(path, stack, dpi, first, total, bounds.widthPt(), bounds.heightPt(),
                    bounds.document(), bounds.groupDepth());
        } finally {
            reader.dispose();
        }
    }

    private static ImagePlus calibrated(Path path, ImageStack stack, int dpi, int first, int total,
            double width, double height, int document, int depth) {
        var result = new ImagePlus(path.getFileName().toString(), stack);
        var calibration = result.getCalibration();
        calibration.setUnit("inch");
        calibration.pixelWidth = calibration.pixelHeight = 1.0 / dpi;
        result.setProperty("Info", "AFP pages: " + (first + 1) + "-" + (first + stack.getSize()) + " of " + total
                + "\nFirst document: " + document + "\nFirst group depth: " + depth
                + "\nPage size (pt): " + width + " x " + height + "\nResolution (dpi): " + dpi
                + "\nVirtual: " + stack.isVirtual());
        return result;
    }

    private static ImagePlus virtualJob(Path path, int dpi) throws IOException {
        var source = new IndexedFile(path);
        var pages = source.pages();
        if (pages.size() == 0) throw new IIOException("Empty AFP job");
        var bounds = pages.get(0);
        int w = PrintRaster.pixels(bounds.widthPt(), dpi);
        int h = PrintRaster.pixels(bounds.heightPt(), dpi);
        checkSize(w, h, 1);
        for (int i = 1; i < pages.size(); i++) {
            var next = pages.get(i);
            if (next.widthPt() != bounds.widthPt() || next.heightPt() != bounds.heightPt())
                throw new IIOException("Mixed AFP page sizes. Select a single page.");
        }
        var stack = new VirtualStack(w, h, pages.size(), "rgb") {
            @Override public void deleteSlice(int n) {
                throw new UnsupportedOperationException("Duplicate the AFP stack before editing");
            }
            @Override public String getSliceLabel(int n) { return "Page " + n; }
            @Override public ImageProcessor getProcessor(int n) {
                try {
                    var raster = source.read(n - 1, dpi).getRaster();
                    return new ColorProcessor(w, h, ((DataBufferInt) raster.getDataBuffer()).getData());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        };
        try {
            return calibrated(path, stack, dpi, 0, pages.size(), bounds.widthPt(), bounds.heightPt(),
                    bounds.document(), bounds.groupDepth());
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }
}
