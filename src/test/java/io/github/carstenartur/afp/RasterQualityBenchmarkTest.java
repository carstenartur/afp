package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.RasterRenderSession;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class RasterQualityBenchmarkTest {
    @Test void compareEqualWorkloads() throws IOException {
        assumeTrue(Boolean.getBoolean("afp.benchmark.rasterQuality"));
        var marks = new ArrayList<PageModel.Mark>();
        for (int line = 0; line < 40; line++)
            marks.add(new PageModel.Text(30.25, 30.5 + line * 16,
                    "AFP rendering reference 0123456789", "SansSerif", 12, 0xff000000));
        var page = new PageModel(595.2, 841.8, marks);
        var policies = RasterRenderSession.TextQuality.values();
        var sessions = new RasterRenderSession[policies.length];
        long[] checksum = {0};
        for (int i = 0; i < policies.length; i++)
            sessions[i] = new RasterRenderSession(1_000_000, policies[i],
                    image -> checksum[0] += image.getRGB(30, 30));
        for (var session : sessions)
            for (int i = 0; i < 100; i++) session.render(page);
        var bean = java.lang.management.ManagementFactory.getThreadMXBean();
        var allocation = bean instanceof com.sun.management.ThreadMXBean extended
                && extended.isThreadAllocatedMemorySupported() ? extended : null;
        if (allocation != null && !allocation.isThreadAllocatedMemoryEnabled())
            allocation.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().threadId();
        long[][] allocated = new long[policies.length][8];
        long[][] samples = new long[policies.length][8];
        for (int round = 0; round < 8; round++) {
            for (int slot = 0; slot < policies.length; slot++) {
                int index = (round + slot) % policies.length;
                long before = allocation == null ? -1 : allocation.getThreadAllocatedBytes(thread);
                long start = System.nanoTime();
                for (int i = 0; i < 100; i++) sessions[index].render(page);
                samples[index][round] = System.nanoTime() - start;
                allocated[index][round] = before < 0 ? -1 : allocation.getThreadAllocatedBytes(thread) - before;
            }
        }
        for (int i = 0; i < policies.length; i++) {
            Arrays.sort(samples[i]);
            double median = (samples[i][3] / 2.0 + samples[i][4] / 2.0) / 100_000.0;
            Arrays.sort(allocated[i]);
            double bytes = (allocated[i][3] / 2.0 + allocated[i][4] / 2.0) / 100.0;
            System.out.printf(Locale.ROOT, "Raster quality %s median us/page=%.3f%n", policies[i], median);
            if (allocated[i][3] >= 0)
                System.out.printf(Locale.ROOT, "Raster quality %s median allocated bytes/page=%.3f%n", policies[i], bytes);
            else System.out.println("Raster quality allocation measurement unavailable");
        }
        System.out.println("Raster quality checksum=" + checksum[0]);
    }
}
