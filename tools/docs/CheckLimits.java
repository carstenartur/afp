// SPDX-License-Identifier: MIT
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.pdf.RasterExport;
import io.github.carstenartur.document.raster.RasterPage;
import io.github.carstenartur.document.raster.RasterTarget;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Exercise the published raster boundaries using empty pages and reusable strips. */
public class CheckLimits {
    private record Blank(double width, double height) implements Page {
        @Override public void replay(Canvas canvas) {}
    }

    private record Limits(int width, int height, int page, int strip) {}

    private static Limits row(List<String> lines, String api) {
        String line = lines.stream().filter(s -> s.startsWith("|") && s.contains("`" + api + "`"))
                .findFirst().orElseThrow(() -> new AssertionError("Missing limits for " + api));
        String[] columns = line.replace(",", "").split("\\|");
        String[] dimensions = columns[2].split("×");
        int page = Integer.parseInt(columns[3].trim());
        String strip = columns[4].trim();
        return new Limits(Integer.parseInt(dimensions[0].trim()), Integer.parseInt(dimensions[1].trim()),
                page, strip.equals("Full page") ? page : Integer.parseInt(strip));
    }

    @FunctionalInterface
    private interface Probe {
        void run(int width, int height, int rows) throws IOException;
    }

    private static void reject(Probe probe, int w, int h, int rows) throws IOException {
        try {
            probe.run(w, h, rows);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Unexpectedly accepted " + w + " x " + h + " with " + rows + " rows");
    }

    private static int side(int pixels) {
        int side = (int) Math.sqrt(pixels);
        if (side * side != pixels) throw new AssertionError("Update square test for " + pixels);
        return side;
    }

    private static void boundaries(Limits limits, Probe probe) throws IOException {
        probe.run(limits.width, 1, 1);
        reject(probe, limits.width + 1, 1, 1);
        probe.run(1, limits.height, 1024);
        reject(probe, 1, limits.height + 1, 1024);

        int page = side(limits.page);
        probe.run(page, page, 128);
        reject(probe, page, page + 1, 128);
        int strip = side(limits.strip);
        probe.run(strip, strip, strip);
        reject(probe, strip, strip + 1, strip + 1);
    }

    private static void target(int w, int h, int bandBytes, int expectedRows) throws IOException {
        int[] received = {0};
        var target = new RasterTarget(72, null, null, (n, width, height, top, rows, pixels) -> {
            if (width != w || height != h || top != received[0] || rows != Math.min(expectedRows, h - top))
                throw new AssertionError("Unexpected RasterTarget strip");
            received[0] += rows;
        });
        var limits = new DocumentJob.Limits(1, 1_000_000, 1_000_000, bandBytes);
        DocumentJob.run(sink -> sink.accept(new Blank(w, h)), target, limits);
        if (received[0] != h) throw new AssertionError("Incomplete RasterTarget page");
    }

    private static void rejectTarget(int width, int height) throws IOException {
        var target = new RasterTarget(72, null, null, (n, w, h, top, rows, pixels) -> {
            throw new AssertionError("Oversized device emitted pixels");
        });
        try {
            DocumentJob.run(sink -> sink.accept(new Blank(width, height)), target, DocumentJob.Limits.DEFAULT);
        } catch (IOException expected) {
            if ("Invalid raster device".equals(expected.getMessage())) return;
            throw expected;
        }
        throw new AssertionError("Unexpectedly accepted RasterTarget " + width + " x " + height);
    }

    public static void main(String[] args) throws IOException {
        var lines = Files.readAllLines(Path.of("document-core/README.md"));
        var single = row(lines, "RasterPage.render");
        var bands = row(lines, "RasterPage.renderBands");
        var export = row(lines, "RasterExport");
        var blank = new Blank(72, 72);
        boundaries(single, (w, h, rows) -> RasterPage.render(blank, w, h));
        Probe replay = (w, h, rows) -> RasterPage.renderBands(blank, w, h, rows, (top, count, pixels) -> {});
        boundaries(bands, replay);
        boundaries(export, (w, h, rows) -> new RasterExport(w, h, rows));
        replay.run(1, bands.height, single.height);
        reject(replay, 1, bands.height, single.height + 1);

        // A byte budget caps the automatically chosen strip height on a very narrow page.
        target(1, bands.height, 4 * single.height, single.height);
        int side = side(bands.page);
        target(side, side, 4 * bands.strip, bands.strip / side);
        target(bands.width, 1, 4 * bands.width, 1);
        rejectTarget(bands.width + 1, 1);
        rejectTarget(1, bands.height + 1);
        rejectTarget(side, side + 1);
        System.out.println("Document Core raster limits match the documented boundaries");
    }
}
