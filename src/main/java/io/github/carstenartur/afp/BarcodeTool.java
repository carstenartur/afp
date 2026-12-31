// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import com.google.zxing.BarcodeFormat;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.analysis.JobAnalyzer;
import io.github.carstenartur.document.analysis.PrintInput;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

/** JVM barcode readback for installed print providers. CSV never includes decoded or expected text. */
public final class BarcodeTool {
    private BarcodeTool() {}

    private static final String USAGE = """
            BarcodeTool afp|ps FILE [--dpi N] [--width PT] [--height PT]
                [--region X,Y,W,H]... [--quiet-px N] [--expect FILE.tsv] [--allow-duplicates]
            """;

    public static void main(String[] args) {
        try {
            int code = run(args, System.out);
            if (System.out.checkError()) throw new IOException("Report write failed");
            System.exit(code);
        } catch (IOException | RuntimeException e) {
            // Parser messages and file names may contain recipient data.
            System.err.println("Barcode scan failed. Check input, regions, limits and expectations.");
            System.err.print(USAGE);
            System.exit(2);
        }
    }

    /** Return 0 on success or 1 for any failed check. Caller owns the output. */
    public static int run(String[] args, OutputStream output) throws IOException {
        if (args.length < 2) throw new IllegalArgumentException(USAGE);
        int dpi = 300, quiet = 1;
        double width = 612, height = 792;
        boolean duplicates = false;
        Path expected = null;
        var regions = new ArrayList<BarcodeStudy.Region>();
        for (int i = 2; i < args.length; i++) {
            if (args[i].equals("--allow-duplicates")) {
                duplicates = true;
                continue;
            }
            if (i + 1 == args.length) throw new IllegalArgumentException(USAGE);
            String value = args[i + 1];
            switch (args[i++]) {
                case "--dpi" -> dpi = Integer.parseInt(value);
                case "--width" -> width = Double.parseDouble(value);
                case "--height" -> height = Double.parseDouble(value);
                case "--quiet-px" -> quiet = Integer.parseInt(value);
                case "--expect" -> expected = Path.of(value);
                case "--region" -> {
                    var r = value.split(",", -1);
                    if (r.length != 4) throw new IllegalArgumentException(USAGE);
                    regions.add(new BarcodeStudy.Region(Integer.parseInt(r[0]), Integer.parseInt(r[1]),
                            Integer.parseInt(r[2]), Integer.parseInt(r[3])));
                }
                default -> throw new IllegalArgumentException(USAGE);
            }
        }
        if (dpi < 1 || dpi > 1200 || quiet < 0 || !(width > 0 && height > 0 && Double.isFinite(width + height)))
            throw new IllegalArgumentException(USAGE);
        var study = new BarcodeStudy(regions);
        if (expected != null) expectations(study, expected);
        var provider = PrintInput.require(args[0]);
        try (var input = new BufferedInputStream(Files.newInputStream(Path.of(args[1])))) {
            JobAnalyzer.scan(provider.source(input, width, height), DocumentJob.Limits.DEFAULT, 0, 0, dpi,
                    new PrintRaster.Session(), study);
        }
        var results = study.results();
        if (results.isEmpty()) throw new IOException("Empty job");
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write("page,region,decodedOnPage,format,quietPixels,quietOk,duplicatePage,duplicateRegion,expectation,status\n");
        int perPage = Math.max(1, regions.size());
        int code = 0;
        for (int start = 0; start < results.size(); start += perPage) {
            var page = results.subList(start, start + perPage);
            long count = page.stream().filter(r -> r.format() != null).count();
            for (var check : page) {
                boolean readable = check.format() != null;
                boolean clear = readable && check.quietPixels() >= quiet;
                boolean pass = clear && (duplicates || check.duplicatePage() == 0)
                        && check.expectation() != BarcodeStudy.Match.MISMATCH;
                if (!pass) code = 1;
                writer.write(check.page() + "," + check.region() + "," + count + ","
                        + (readable ? check.format().name() : "UNREADABLE") + ","
                        + check.quietPixels() + "," + clear + "," + check.duplicatePage() + ","
                        + check.duplicateRegion() + "," + check.expectation() + "," + (pass ? "PASS" : "FAIL") + "\n");
            }
        }
        writer.flush();
        return code;
    }

    private static void expectations(BarcodeStudy study, Path path) throws IOException {
        final int limit = 8_000_000;
        try (var input = Files.newInputStream(path)) {
            byte[] data = input.readNBytes(limit + 1);
            if (data.length == 0 || data.length > limit) throw new IOException("Invalid expectation size");
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            text.lines().forEach(line -> {
                String[] fields = line.split("\t", 4);
                if (fields.length != 4) throw new IllegalArgumentException("Invalid expectation");
                study.expect(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                        BarcodeFormat.valueOf(fields[2]), fields[3]);
            });
        }
    }
}
