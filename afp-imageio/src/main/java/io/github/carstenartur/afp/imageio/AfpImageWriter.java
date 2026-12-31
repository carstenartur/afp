// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.AfpRasterWriter;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.OutputStream;
import javax.imageio.*;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageOutputStream;

/** Write one physical AFP document per sequence. Discard partial output after failure or abort. */
public final class AfpImageWriter extends ImageWriter {
    private AfpRasterWriter sequence;
    private int page;
    private boolean failed;

    AfpImageWriter(AfpImageWriterSpi provider) { super(provider); }

    @Override public void setOutput(Object output) {
        super.setOutput(output);
        sequence = null;
        failed = false;
        page = 0;
    }

    @Override public void dispose() { setOutput(null); super.dispose(); }
    @Override public AfpImageWriteParam getDefaultWriteParam() { return new AfpImageWriteParam(); }
    @Override public IIOMetadata getDefaultStreamMetadata(ImageWriteParam param) { return null; }
    @Override public IIOMetadata getDefaultImageMetadata(ImageTypeSpecifier type, ImageWriteParam param) { return null; }
    @Override public IIOMetadata convertStreamMetadata(IIOMetadata metadata, ImageWriteParam param) { return null; }
    @Override public IIOMetadata convertImageMetadata(IIOMetadata metadata, ImageTypeSpecifier type,
                                                      ImageWriteParam param) { return null; }
    @Override public boolean canWriteSequence() { return true; }

    private ImageOutputStream stream() {
        if (output == null) throw new IllegalStateException("Missing ImageOutputStream");
        if (failed) throw new IllegalStateException("Discard incomplete AFP and set a new output");
        return (ImageOutputStream) output;
    }

    @Override public void prepareWriteSequence(IIOMetadata metadata) throws IOException {
        if (sequence != null) throw new IllegalStateException("Sequence already open");
        var out = stream();
        sequence = new AfpRasterWriter(new OutputStream() {
            @Override public void write(int b) throws IOException { out.write(b); }
            @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
        });
        page = 0;
        failed = true;
        sequence.begin();
        failed = false;
    }

    @Override public void writeToSequence(IIOImage image, ImageWriteParam params) throws IOException {
        var out = stream();
        if (sequence == null) throw new IllegalStateException("No sequence");
        if (image == null || image.hasRaster()) throw new IllegalArgumentException("Expected a RenderedImage");
        var param = params == null ? getDefaultWriteParam() : params;
        if (param.getSourceBands() != null) throw new IIOException("Band selection unsupported");
        var picture = image.getRenderedImage();
        var area = new Rectangle(picture.getMinX(), picture.getMinY(), picture.getWidth(), picture.getHeight());
        if (param.getSourceRegion() != null) area = area.intersection(param.getSourceRegion());
        int stepX = param.getSourceXSubsampling(), stepY = param.getSourceYSubsampling();
        int ox = param.getSubsamplingXOffset(), oy = param.getSubsamplingYOffset();
        if (area.width <= ox || area.height <= oy) throw new IIOException("Empty source region");
        int width = 1 + (area.width - ox - 1) / stepX;
        int height = 1 + (area.height - oy - 1) / stepY;
        if (width > 16384 || height > 16384 || (long) width * height > 40_000_000L
                || area.width > 65535 || (long) area.x + area.width > Integer.MAX_VALUE
                || (long) area.y + area.height > Integer.MAX_VALUE) throw new IIOException("Raster size limit");
        var options = param instanceof AfpImageWriteParam afp ? afp : getDefaultWriteParam();
        var samples = new Samples(picture, options);
        clearAbortRequest();
        failed = true;
        processImageStarted(page);
        sequence.startPage(width, height, options.getDpi());
        int rows = Math.min(128, 1_000_000 / width);
        for (int top = 0; top < height; top += rows) {
            if (abortRequested()) { processWriteAborted(); return; }
            var band = samples.copy(area.x + ox, area.y + oy + top * stepY, stepX, stepY,
                    width, Math.min(rows, height - top));
            sequence.band(band, top, samples.compression, samples.quality);
            out.flushBefore(out.getStreamPosition());
            processImageProgress(100f * (top + band.getHeight()) / height);
        }
        if (abortRequested()) { processWriteAborted(); return; }
        sequence.endPage();
        page++;
        failed = false;
        processImageComplete();
    }

    @Override public void endWriteSequence() throws IOException {
        var out = stream();
        if (sequence == null || page == 0) throw new IllegalStateException("No complete AFP pages");
        failed = true;
        sequence.finish();
        out.flushBefore(out.getStreamPosition());
        sequence = null;
        failed = false;
    }

    @Override public void write(IIOMetadata metadata, IIOImage image, ImageWriteParam params) throws IOException {
        prepareWriteSequence(metadata);
        writeToSequence(image, params);
        if (!failed) endWriteSequence();
    }
}
