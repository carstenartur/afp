package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageStreamingLoadTest {
    @Test void streamsGeneratedPages() throws IOException {
        int pages = Integer.getInteger("afp.load.pages", 10000);
        assertTrue(pages > 0);
        boolean text = Boolean.getBoolean("afp.load.text");
        boolean image = Boolean.getBoolean("afp.load.image");
        int lines = Integer.getInteger("afp.load.lines", 1);
        assertTrue(lines > 0 && lines <= 100);
        int warmups = Integer.getInteger("afp.load.warmups", 0);
        int repetitions = Integer.getInteger("afp.load.repetitions", 1);
        assertTrue(warmups >= 0 && repetitions > 0);
        for (int i = 0; i < warmups; i++) {
            reader(text).read(new GeneratedDocument(pages, text, image, lines), new RenderSession(System.getProperty("afp.load.backend", "none"))::render);
        }
        for (int i = 0; i < repetitions; i++) measure(pages, text, image, lines);
    }

    private static void measure(int pages, boolean text, boolean image, int lines) throws IOException {
        var input = new GeneratedDocument(pages, text, image, lines);
        int[] count = {0};
        var memory = ManagementFactory.getMemoryMXBean();
        var pools = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(p -> p.getType() == java.lang.management.MemoryType.HEAP).toList();
        pools.forEach(java.lang.management.MemoryPoolMXBean::resetPeakUsage);
        long before = memory.getHeapMemoryUsage().getUsed();
        var threadBean = ManagementFactory.getThreadMXBean();
        var allocation = threadBean instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled() ? bean : null;
        long allocatedBefore = allocation == null ? -1 : allocation.getCurrentThreadAllocatedBytes();
        String backend = System.getProperty("afp.load.backend", "none");
        assertTrue(java.util.Set.of("none", "svg", "java2d", "java2d-reuse", "java2d-session").contains(backend));
        var session = new RenderSession(backend);
        long start = System.nanoTime();
        reader(text).read(input, page -> {
            assertEquals(600.0, page.width());
            assertEquals((text ? lines : 0) + (image ? 1 : 0), page.marks().size());
            if (image) {
                var raster = assertInstanceOf(io.github.carstenartur.afp.render.PageModel.Image.class, page.marks().getLast());
                assertEquals(8, raster.pixelWidth());
                assertEquals(2, raster.pixelHeight());
            }
            session.render(page);
            count[0]++;
        });
        long elapsed = System.nanoTime() - start;
        long allocatedAfter = allocation == null ? -1 : allocation.getCurrentThreadAllocatedBytes();
        assertEquals(pages, count[0]);
        System.out.println("AFP backend=" + backend);
        for (var pool : pools) {
            System.out.printf(java.util.Locale.ROOT, "AFP heapPool=%s peakUsed=%d%n",
                    pool.getName(), pool.getPeakUsage().getUsed());
        }
        if (allocatedBefore >= 0 && allocatedAfter >= allocatedBefore) {
            System.out.printf(java.util.Locale.ROOT, "AFP allocatedBytes=%d bytesPerPage=%.2f%n",
                    allocatedAfter - allocatedBefore, (allocatedAfter - allocatedBefore) / (double) pages);
        }
        System.out.printf(java.util.Locale.ROOT,
                "AFP synthetic pages=%d elapsedMs=%.3f pagesPerSecond=%.1f heapBefore=%d heapAfter=%d%n",
                pages, elapsed / 1e6, pages * 1e9 / elapsed, before, memory.getHeapMemoryUsage().getUsed());
    }

    @Test void reusedRasterMatchesFreshRasterAcrossPages() throws IOException {
        var reused = new RenderSession("java2d-reuse");
        var fresh = new RenderSession("java2d");
        for (var page : java.util.List.of(
                new io.github.carstenartur.afp.render.PageModel(32, 24, java.util.List.of(
                        new io.github.carstenartur.afp.render.PageModel.Line(1, 1, 20, 20, 2, 0xff000000))),
                new io.github.carstenartur.afp.render.PageModel(32, 24, java.util.List.of()),
                new io.github.carstenartur.afp.render.PageModel(16, 12, java.util.List.of()))) {
            reused.render(page);
            fresh.render(page);
            int w = fresh.lastRaster.getWidth(), h = fresh.lastRaster.getHeight();
            assertArrayEquals(fresh.lastRaster.getRGB(0, 0, w, h, null, 0, w),
                    reused.lastRaster.getRGB(0, 0, w, h, null, 0, w));
        }
    }

    private static final class RenderSession {
        private final String backend;
        private final io.github.carstenartur.afp.render.RasterRenderSession production = new io.github.carstenartur.afp.render.RasterRenderSession(20_000_000L, image -> {});
        private java.awt.image.BufferedImage reusable;
        private java.awt.image.BufferedImage lastRaster;
        RenderSession(String backend) { this.backend = backend; }
        void render(io.github.carstenartur.afp.render.PageModel page) throws IOException {
    switch (backend) {
        case "svg" -> {
            var output = new java.io.StringWriter();
            new io.github.carstenartur.afp.render.SvgRenderer(output).render(page);
            assertTrue(output.toString().endsWith("</svg>\n"));
        }
        case "java2d-session" -> production.render(page);
        case "java2d", "java2d-reuse" -> {
            int width = (int) Math.ceil(page.width()), height = (int) Math.ceil(page.height());
            boolean reuse = backend.equals("java2d-reuse");
            var target = reuse && reusable != null && reusable.getWidth() == width && reusable.getHeight() == height
                    ? reusable : new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            if (reuse) reusable = target;
            lastRaster = target;
            var graphics = target.createGraphics();
            try {
                if (reuse) {
                    graphics.setComposite(java.awt.AlphaComposite.Clear);
                    graphics.fillRect(0, 0, width, height);
                    graphics.setComposite(java.awt.AlphaComposite.SrcOver);
                }
                new io.github.carstenartur.afp.render.Java2DRenderer(graphics).render(page);
            } finally {
                graphics.dispose();
            }
        }
        default -> { }
    }
    }

    }

    private static AfpPageReader reader(boolean text) {
        if (!text) return new AfpPageReader();
        return new AfpPageReader(new io.github.carstenartur.afp.model.FontResource(
                "Serif", java.nio.charset.StandardCharsets.UTF_8, 12, java.util.Map.of()));
    }

    /** Holds only one encoded page plus the document delimiters. */
    private static final class GeneratedDocument extends InputStream {
        private final byte[] page;
        private final byte[] end;
        private byte[] current;
        private int offset;
        private int remaining;
        private boolean ended;

        GeneratedDocument(int pages, boolean text, boolean image, int lines) throws IOException {
            remaining = pages;
            current = encode(0xd3a8a8);
            end = encode(0xd3a9a8);
            var out = new ByteArrayOutputStream();
            out.write(encode(0xd3a8af));
            out.write(encode(0xd3a8c9));
            new StructuredField(0xd3a6af, 0, 0,
                    new byte[]{0,0,0,120,0,(byte)240,0,0,100,0,0,100,0,0,0}).write(out);
            out.write(encode(0xd3a9c9));
            if (text) {
                out.write(encode(0xd3a89b));
                byte[] content = "Synthetic invoice line: item 001 quantity 2 amount 12.34".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                for (int line = 0; line < lines; line++) {
                    int baseline = 20 + line * 10;
                    var payload = new ByteArrayOutputStream();
                    payload.write(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,10,
                            4,(byte)0xd3,(byte)(baseline >>> 8),(byte)baseline,
                            (byte)(content.length + 2),(byte)0xda});
                    payload.write(content);
                    new StructuredField(0xd3ee9b, 0, 0, payload.toByteArray()).write(out);
                }
                out.write(encode(0xd3a99b));
            }
            if (image) {
                out.write(encode(0xd3a8fb));
                new StructuredField(0xd3eefb,0,0,new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,(byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                        (byte)0x95,2,3,1,(byte)0xfe,(byte)0x92,0,2,(byte)0x80,1,(byte)0x93,0,0x71,0}).write(out);
                out.write(encode(0xd3a9fb));
            }
            out.write(encode(0xd3a9af));
            page = out.toByteArray();
        }

        @Override public int read() {
            if (offset == current.length) {
                if (remaining > 0) {
                    current = page;
                    remaining--;
                } else if (!ended) {
                    current = end;
                    ended = true;
                } else {
                    return -1;
                }
                offset = 0;
            }
            return Byte.toUnsignedInt(current[offset++]);
        }

        private static byte[] encode(int id) throws IOException {
            var out = new ByteArrayOutputStream();
            new StructuredField(id, 0, 0, new byte[0]).write(out);
            return out.toByteArray();
        }
    }
}
