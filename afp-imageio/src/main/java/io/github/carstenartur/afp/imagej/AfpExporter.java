// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imagej;

import ij.IJ;
import ij.ImagePlus;
import ij.gui.GenericDialog;
import ij.io.SaveDialog;
import ij.plugin.PlugIn;
import io.github.carstenartur.afp.imageio.AfpImageWriterSpi;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.IIOException;
import javax.imageio.stream.FileImageOutputStream;

/** Export the displayed RGB values for each ImageJ slice as one raster AFP page. */
public final class AfpExporter implements PlugIn {
    @Override public void run(String arg) {
        var image = IJ.getImage();
        var calibration = image.getCalibration();
        double dpi = 1.0 / calibration.pixelWidth;
        int suggested = "inch".equals(calibration.getUnit()) && dpi >= 1 && dpi <= 1200
                ? (int) Math.round(dpi) : 72;
        try {
            var dialog = new GenericDialog("AFP raster job");
            dialog.addNumericField("Resolution (dpi)", suggested, 0);
            dialog.addNumericField("Slice (0 for all)", 0, 0);
            dialog.addMessage("Each slice becomes a separate RGB page. Choose a new file.");
            dialog.showDialog();
            if (dialog.wasCanceled()) return;
            int resolution = AfpImporter.integer(dialog.getNextNumber());
            int slice = AfpImporter.integer(dialog.getNextNumber());
            var save = new SaveDialog("Save AFP raster job", image.getShortTitle(), ".afp");
            String name = save.getFileName();
            if (name != null) write(image, Path.of(save.getDirectory(), name), resolution, slice);
        } catch (IOException | IllegalArgumentException ex) {
            IJ.handleException(ex);
        }
    }

    /** Export the full stack to a fresh filename in a trusted directory. */
    public static void write(ImagePlus image, Path output, int dpi) throws IOException {
        write(image, output, dpi, 0);
    }

    /** Choose one slice by one-based ordinal, or zero for the entire stack in storage order. */
    public static void write(ImagePlus image, Path output, int dpi, int slice) throws IOException {
        var stack = image.getStack();
        int total = stack.getSize();
        if (total == 0 || slice < 0 || slice > total) throw new IIOException("Invalid ImageJ slice selection");
        int first = slice == 0 ? 1 : slice;
        int last = slice == 0 ? total : slice;
        AfpImporter.checkSize(stack.getWidth(), stack.getHeight(), last - first + 1);
        var target = output.toAbsolutePath();
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        var writer = new AfpImageWriterSpi().createWriterInstance(null);
        var param = writer.getDefaultWriteParam();
        param.setDpi(dpi);
        Path temporary = Files.createTempFile(target.getParent(), ".imagej-afp-", ".part");
        try {
            try (var out = new FileImageOutputStream(temporary.toFile())) {
                writer.setOutput(out);
                writer.prepareWriteSequence(null);
                for (int i = first; i <= last; i++) {
                    var plane = stack.getProcessor(i);
                    if (plane.getWidth() != stack.getWidth() || plane.getHeight() != stack.getHeight())
                        throw new IIOException("Mixed ImageJ slice sizes");
                    var rgb = plane.convertToRGB().getBufferedImage();
                    writer.writeToSequence(new IIOImage(rgb, null, null), param);
                }
                writer.endWriteSequence();
            }
            Files.move(temporary, target);
        } finally {
            writer.dispose();
            Files.deleteIfExists(temporary);
        }
    }
}
