// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.*;
import javax.imageio.event.IIOReadProgressListener;
import javax.imageio.event.IIOWriteProgressListener;
import javax.imageio.stream.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EventsTest implements IIOReadProgressListener, IIOWriteProgressListener {
    private final List<String> events = new ArrayList<>();
    private boolean abort;

    @Test void thumbnailsProgressCancelAndReset() throws IOException {
        var data = WriterTest.encode(WriterTest.pattern(132, 511), null);
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var r = new AfpImageReaderSpi().createReaderInstance(null);
            r.setInput(input);
            var meta = r.getImageMetadata(0);
            assertEquals(511, meta.heightPt());
            assertEquals("Dimension", meta.getAsTree("javax_imageio_1.0").getFirstChild().getNodeName());
            assertEquals(256, r.getThumbnailHeight(0,0));
            assertEquals(66, r.getThumbnailWidth(0,0));
            assertThrows(IndexOutOfBoundsException.class, () -> r.readThumbnail(0,1));
            r.addIIOReadProgressListener(this);
            assertEquals(256, r.readThumbnail(0,0).getHeight());
            assertEquals(List.of("thumb","done"),events);
            events.clear();
            abort = true;
            r.read(0);
            assertEquals(List.of("start","abort"), events);
            abort = false;
            events.clear();
            r.read(0);
            assertEquals(List.of("start","done"), events);
            r.dispose();
        }
    }

    @Test void abortedWriterRequiresFreshOutput() throws IOException {
        var writer = new AfpImageWriterSpi().createWriterInstance(null);
        writer.addIIOWriteProgressListener(this);
        var page = new IIOImage(WriterTest.pattern(13,300), null, null);
        try (var out = new MemoryCacheImageOutputStream(new ByteArrayOutputStream())) {
            writer.setOutput(out);
            writer.write(null, page, null);
            assertEquals(List.of("start","abort"), events);
            assertThrows(IllegalStateException.class, writer::endWriteSequence);
            assertThrows(IllegalStateException.class, () -> writer.writeToSequence(page,null));
        }
        writer.dispose();
    }

    public void imageStarted(ImageWriter writer, int i) { events.add("start"); }
    public void imageProgress(ImageWriter writer, float n) { writer.abort(); }
    public void imageComplete(ImageWriter writer) { events.add("done"); }
    public void thumbnailStarted(ImageWriter writer, int i, int t) { fail(); }
    public void thumbnailProgress(ImageWriter writer, float n) { fail(); }
    public void thumbnailComplete(ImageWriter writer) { fail(); }
    public void writeAborted(ImageWriter writer) { events.add("abort"); }
    public void imageStarted(ImageReader reader, int i) { events.add("start"); }
    public void imageProgress(ImageReader reader, float n) { if (abort) reader.abort(); }
    public void imageComplete(ImageReader reader) { events.add("done"); }
    public void thumbnailStarted(ImageReader reader, int i, int t) { events.add("thumb"); }
    public void thumbnailProgress(ImageReader reader, float n) { assertTrue(n > 0 && n <= 100); }
    public void thumbnailComplete(ImageReader reader) { events.add("done"); }
    public void readAborted(ImageReader reader) { events.add("abort"); }
    public void sequenceStarted(ImageReader reader, int i) {}
    public void sequenceComplete(ImageReader reader) {}
}
