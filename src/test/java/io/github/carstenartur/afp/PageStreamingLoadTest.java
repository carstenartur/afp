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
        int warmups = Integer.getInteger("afp.load.warmups", 0);
        int repetitions = Integer.getInteger("afp.load.repetitions", 1);
        assertTrue(warmups >= 0 && repetitions > 0);
        for (int i = 0; i < warmups; i++) {
            new AfpPageReader().read(new GeneratedDocument(pages), page -> {});
        }
        for (int i = 0; i < repetitions; i++) measure(pages);
    }

    private static void measure(int pages) throws IOException {
        var input = new GeneratedDocument(pages);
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
        long start = System.nanoTime();
        new AfpPageReader().read(input, page -> {
            assertEquals(600.0, page.width());
            count[0]++;
        });
        long elapsed = System.nanoTime() - start;
        long allocatedAfter = allocation == null ? -1 : allocation.getCurrentThreadAllocatedBytes();
        assertEquals(pages, count[0]);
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

    /** Holds only one encoded page plus the document delimiters. */
    private static final class GeneratedDocument extends InputStream {
        private final byte[] page;
        private final byte[] end;
        private byte[] current;
        private int offset;
        private int remaining;
        private boolean ended;

        GeneratedDocument(int pages) throws IOException {
            remaining = pages;
            current = encode(0xd3a8a8);
            end = encode(0xd3a9a8);
            var out = new ByteArrayOutputStream();
            out.write(encode(0xd3a8af));
            out.write(encode(0xd3a8c9));
            new StructuredField(0xd3a6af, 0, 0,
                    new byte[]{0,0,0,120,0,(byte)240,0,0,100,0,0,100,0,0,0}).write(out);
            out.write(encode(0xd3a9c9));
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
