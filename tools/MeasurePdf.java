package io.github.carstenartur.afp.render;

import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.document.pdf.PdfDocument;

import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;

/** Local sequential benchmark. Same page input, discard both outputs, include encoding. */
class MeasurePdf {
    public static void main(String[] args) throws Exception {
        var stats = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        var input = Path.of(args[0]);
        var profile = Files.readAllBytes(Path.of(args[1]));
        var font = Files.readAllBytes(Path.of(args[2]));
        var reader =
                new AfpPageReader(
                        new io.github.carstenartur.afp.model.FontResource(
                                "Monospaced",
                                java.nio.charset.Charset.forName("IBM500"),
                                10,
                                java.util.Map.of()),
                        java.util.Map.of(),
                        java.util.Map.of(),
                        new DocumentLimits(100_000_000, 64_000_000, 8_000_000));
        for (int i = 0; i < 8; i++) {
            boolean pdf = i % 4 == 0 || i % 4 == 3;
            int[] n = {0};
            long start = System.nanoTime(), before = stats.getCurrentThreadAllocatedBytes();
            try (var in = Files.newInputStream(input)) {
                var stream = OutputStream.nullOutputStream();
                var doc =
                        pdf
                                ? new PdfDocument(stream, font, profile, new byte[16], 512L << 20)
                                : null;
                var text = new OutputStreamWriter(stream, java.nio.charset.StandardCharsets.UTF_8);
                var photos = new SvgWriter.JpegCache();
                var paths = new SvgWriter.OutlineCache();
                PageRenderer sink =
                        pdf
                                ? PageRenderer.to(doc)
                                : page ->
                                        new SvgWriter(
                                                        text,
                                                        RasterImages::png,
                                                        p -> null,
                                                        photos,
                                                        paths)
                                                .render(page);
                reader.read(
                        in,
                        page -> {
                            sink.render(page);
                            n[0]++;
                        },
                        AfpResourceLibrary.EMPTY,
                        .4);
                if (pdf) doc.finish();
                else text.flush();
            }
            long bytes = stats.getCurrentThreadAllocatedBytes() - before;
            System.out.printf(
                    java.util.Locale.ROOT,
                    "%s %s %d %d %.3f %.1f%n",
                    input.getFileName(),
                    pdf ? "PDF" : "SVG",
                    i,
                    n[0],
                    (System.nanoTime() - start) / 1e9,
                    bytes / 1048576.);
        }
    }
}
