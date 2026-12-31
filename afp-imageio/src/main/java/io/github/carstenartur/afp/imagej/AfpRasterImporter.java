// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imagej;

import ij.IJ;
import ij.ImagePlus;
import ij.gui.GenericDialog;
import ij.io.OpenDialog;
import ij.plugin.PlugIn;
import ij.process.ColorProcessor;
import io.github.carstenartur.afp.imageio.AfpImageReaderSpi;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.IIOException;
import javax.imageio.stream.FileImageInputStream;

/** Read an embedded raster at its decoded pixel dimensions, independent of page scaling. */
public final class AfpRasterImporter implements PlugIn {
    @Override public void run(String arg) {
        var chooser = new OpenDialog("Open AFP raster source", arg);
        // Read the name once so ImageJ records one open option.
        String name = chooser.getFileName();
        if (name == null) return;
        Path path = Path.of(chooser.getDirectory(), name);
        var dialog = new GenericDialog("AFP embedded raster");
        dialog.addNumericField("Page", 1, 0);
        dialog.addNumericField("Image", 1, 0);
        dialog.showDialog();
        if (dialog.wasCanceled()) return;
        try {
            open(path, AfpImporter.integer(dialog.getNextNumber()),
                    AfpImporter.integer(dialog.getNextNumber())).show();
        } catch (IOException | IllegalArgumentException ex) {
            IJ.handleException(ex);
        }
    }

    public static ImagePlus open(Path path, int page, int image) throws IOException {
        var reader = new AfpImageReaderSpi().createReaderInstance(null);
        try (var stream = new FileImageInputStream(path.toFile())) {
            reader.setInput(stream);
            if (page < 1 || page > reader.getNumImages(true)) throw new IIOException("Invalid AFP page");
            var raster = reader.embeddedImage(page - 1, image);
            int w = raster.pixelWidth(), h = raster.pixelHeight();
            AfpImporter.checkSize(w, h, 1);
            var result = new ImagePlus(path.getFileName() + " #" + page + "." + image,
                    new ColorProcessor(w, h, raster.argb()));
            result.setProperty("Info", "AFP page: " + page + "\nRaster placement: " + image
                    + "\nNative pixels: " + w + " x " + h + "\nCMYK source: " + raster.hasCmyk()
                    + "\nDisplay: RGB");
            return result;
        } finally {
            reader.dispose();
        }
    }
}
