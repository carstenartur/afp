// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.AfpPageIndex;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.desktop.DocumentImageReader;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.*;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

/** Seekable ImageIO adapter. A single physical scan indexes the original stream. */
public final class AfpImageReader extends DocumentImageReader {
    private static final ImageTypeSpecifier ARGB =
            ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_ARGB);
    private final boolean ioca;
    private PageModel.Image image;
    private long start;
    private AfpPageIndex pages;

    AfpImageReader(ImageReaderSpi provider) {
        super(provider);
        ioca = provider instanceof IocaImageReaderSpi;
    }

    @Override public void setInput(Object source, boolean forward, boolean ignore) {
        super.setInput(source, forward, ignore);
        pages = null;
        image = null;
        try { start = source == null ? 0 : stream().getStreamPosition(); }
        catch (IOException e) { throw new IllegalArgumentException("Invalid ImageIO stream", e); }
    }

    @Override public void dispose() { setInput(null); super.dispose(); }
    @Override public AfpImageReadParam getDefaultReadParam() { return new AfpImageReadParam(); }

    private ImageInputStream stream() {
        if (input == null) throw new IllegalStateException("Missing ImageInputStream");
        return (ImageInputStream) input;
    }

    private InputStream original() {
        return new BufferedInputStream(new FieldInput(stream(), start, -1));
    }

    /** Standalone IOCA preserves original process samples via hasCmyk() and ink(index). */
    public PageModel.Image readIocaImage() throws IOException {
        if (!ioca) throw new IllegalStateException("Expected standalone IOCA input");
        if (image == null) image = new AfpPageReader().readImage(original());
        return image;
    }

    private AfpPageIndex index() throws IOException {
        if (pages == null) pages = AfpPageIndex.read(original());
        return pages;
    }

    private void check(int i) throws IOException {
        stream();
        if (i < minIndex || i >= (ioca ? 1 : index().size())) throw new IndexOutOfBoundsException("Page " + i);
    }

    @Override public int getNumImages(boolean search) throws IOException {
        stream();
        if (search && seekForwardOnly) throw new IllegalStateException("Forward-only input");
        if (ioca) return 1;
        return pages == null && !search ? -1 : index().size();
    }

    @Override public Iterator<ImageTypeSpecifier> getImageTypes(int i) throws IOException {
        check(i);
        return List.of(ARGB).iterator();
    }

    @Override public IIOMetadata getStreamMetadata() { return null; }
    @Override public AfpImageMetadata getImageMetadata(int i) throws IOException {
        check(i);
        if (ioca) {
            var nativeImage = readIocaImage();
            return new AfpImageMetadata(0, 0, nativeImage.pixelWidth(), nativeImage.pixelHeight(),
                    nativeImage.width(), nativeImage.height(), nativeImage.hasCmyk());
        }
        var e = pages.get(i);
        return new AfpImageMetadata(e.document(), e.groupDepth(), getWidth(i), getHeight(i),
                e.widthPt(), e.heightPt(), false);
    }

    @Override public boolean readerSupportsThumbnails() { return true; }
    @Override public int getNumThumbnails(int i) throws IOException { check(i); return 1; }

    private int scale(int i, int thumb) throws IOException {
        if (thumb != 0) throw new IndexOutOfBoundsException("Thumbnail " + thumb);
        return 1 + (Math.max(getWidth(i), getHeight(i)) - 1) / 256;
    }

    @Override public int getThumbnailWidth(int i, int thumb) throws IOException {
        return 1 + (getWidth(i) - 1) / scale(i, thumb);
    }

    @Override public int getThumbnailHeight(int i, int thumb) throws IOException {
        return 1 + (getHeight(i) - 1) / scale(i, thumb);
    }

    @Override public BufferedImage readThumbnail(int i, int thumb) throws IOException {
        var param = getDefaultReadParam();
        int step = scale(i, thumb);
        param.setSourceSubsampling(step, step, 0, 0);
        return render(i, param, true);
    }

    @Override public int getWidth(int i) throws IOException {
        check(i);
        if (ioca) return readIocaImage().pixelWidth();
        return PrintRaster.pixels(pages.get(i).widthPt(), 72);
    }

    @Override public int getHeight(int i) throws IOException {
        check(i);
        if (ioca) return readIocaImage().pixelHeight();
        return PrintRaster.pixels(pages.get(i).heightPt(), 72);
    }

    private void add(List<InputStream> parts, AfpPageIndex.Range range) {
        if (range != null) parts.add(new FieldInput(stream(), start + range.offset(), range.length()));
    }

    private InputStream pageStream(int i) {
        var parts = new ArrayList<InputStream>();
        var entry = pages.get(i);
        for (var range : pages.resources()) add(parts, range);
        add(parts, entry.documentStart());
        add(parts, entry.medium());
        add(parts, entry.page());
        parts.add(new ByteArrayInputStream(new byte[]{0x5a,0,8,(byte)0xd3,(byte)0xa9,(byte)0xa8,0,0,0}));
        return new BufferedInputStream(new SequenceInputStream(Collections.enumeration(parts)));
    }

    /** Decode one raster placement without rendering or resampling the page. */
    public PageModel.Image embeddedImage(int page, int ordinal) throws IOException {
        if (ioca || ordinal < 1) throw new IIOException("Expected AFP and a positive image number");
        check(page);
        var images = new ArrayList<PageModel.Image>();
        try (var in = pageStream(page)) {
            getDefaultReadParam().getPageReader().read(in, model -> {
                for (var mark : model.marks()) {
                    while (mark instanceof PageModel.Positioned placed) mark = placed.mark();
                    if (mark instanceof PageModel.Image raster && raster.vector() == null) images.add(raster);
                }
            });
        }
        if (ordinal > images.size()) throw new IIOException("Raster images on page: " + images.size());
        return images.get(ordinal - 1);
    }

    /** Reuse one physical index without keeping a file descriptor open between reads. */
    public static final class IndexedFile {
        private final Path path;
        private final BasicFileAttributes original;
        private final AfpPageIndex index;

        public IndexedFile(Path path) throws IOException {
            this.path = path.toAbsolutePath();
            original = Files.readAttributes(this.path, BasicFileAttributes.class);
            try (var in = new BufferedInputStream(Files.newInputStream(this.path))) {
                index = AfpPageIndex.read(in);
            }
        }

        public AfpPageIndex pages() { return index; }

        public BufferedImage read(int page, int dpi) throws IOException {
            var now = Files.readAttributes(path, BasicFileAttributes.class);
            if (now.size() != original.size() || !now.lastModifiedTime().equals(original.lastModifiedTime())
                    || !Objects.equals(now.fileKey(), original.fileKey()))
                throw new IIOException("AFP source changed. Reopen the job.");
            var reader = new AfpImageReaderSpi().createReaderInstance(null);
            try (var in = new FileImageInputStream(path.toFile())) {
                reader.setInput(in);
                reader.pages = index;
                var options = reader.getDefaultReadParam();
                options.setDpi(dpi);
                return reader.read(page, options);
            } finally {
                reader.dispose();
            }
        }
    }

    @Override public BufferedImage read(int i, ImageReadParam param) throws IOException {
        return render(i, param == null ? getDefaultReadParam() : param, false);
    }

    private BufferedImage render(int i, ImageReadParam param, boolean thumbnail) throws IOException {
        check(i);
        if (seekForwardOnly) minIndex = i;
        clearAbortRequest();
        var options = param instanceof AfpImageReadParam afp ? afp : getDefaultReadParam();
        int dpi = resolution(param);
        var entry = ioca ? null : pages.get(i);
        var nativeImage = ioca ? decode(options) : null;
        int w = ioca ? nativeImage.pixelWidth() : PrintRaster.pixels(entry.widthPt(), dpi);
        int h = ioca ? nativeImage.pixelHeight() : PrintRaster.pixels(entry.heightPt(), dpi);
        if ((long) w * h > 100_000_000L) throw new IIOException("Page pixel limit");
        var src = new Rectangle();
        var dst = new Rectangle();
        var size = layout(param, w, h, ARGB, 40_000_000, src, dst);
        var result = param.getDestination() == null
                ? ARGB.createBufferedImage(size.width, size.height) : param.getDestination();
        int dx = param.getSourceXSubsampling(), dy = param.getSourceYSubsampling();
        if (thumbnail) processThumbnailStarted(i, 0);
        else processImageStarted(i);
        try {
            if (abortRequested()) throw new Stop();
            if (ioca) {
                for (int y = 0; y < dst.height; y++) {
                    int at = (src.y + dy * y) * w + src.x;
                    for (int x = 0; x < dst.width; x++)
                        result.setRGB(dst.x + x, dst.y + y, nativeImage.pixel(at + x * dx));
                    if ((y & 31) == 31 || y + 1 == dst.height) progress(thumbnail, y+1, dst.height);
                }
            } else try (var in = pageStream(i)) {
                options.getPageReader().source(in, options.getResources(), 0).emit(page -> {
                    if (page.width() != entry.widthPt() || page.height() != entry.heightPt())
                        throw new IIOException("Indexed page geometry changed");
                    new PrintRaster.Session().read(page, w, h, Math.min(128, h), (top, rows, pixels) -> {
                        for (int y = top; y < top + rows; y++) {
                            int relative = y - src.y;
                            if (relative < 0 || relative >= src.height || relative % dy != 0) continue;
                            int target = dst.y + relative / dy;
                            int first = (y - top) * w + src.x;
                            if (dx == 1) result.setRGB(dst.x, target, dst.width, 1, pixels, first, w);
                            else for (int x = 0; x < dst.width; x++)
                                result.setRGB(dst.x + x, target, pixels[first + dx * x]);
                        }
                        progress(thumbnail, top + rows, h);
                    });
                });
            }
        } catch (Stop stop) {
            processReadAborted();
            return result;
        }
        if (thumbnail) processThumbnailComplete();
        else processImageComplete();
        return result;
    }

    private PageModel.Image decode(AfpImageReadParam options) throws IOException {
        return options.customReader() ? options.getPageReader().readImage(original()) : readIocaImage();
    }

    private void progress(boolean thumbnail, int rows, int total) throws Stop {
        if (thumbnail) processThumbnailProgress(100f * rows / total);
        else processImageProgress(100f * rows / total);
        if (abortRequested()) throw new Stop();
    }

    private static final class Stop extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
