// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpComposer;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpReprint;
import io.github.carstenartur.document.analysis.JobComparison;
import io.github.carstenartur.document.analysis.PrintInput;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Run with both providers on the class path. No platform PostScript interpreter or device. */
public final class PostScriptToAfp {
    private static final byte[] PROGRAM = ("12 45 36 18 rectfill showpage\n"
            + "0 1 1 setrgbcolor 0 0 36 72 rectfill showpage\n").getBytes(StandardCharsets.US_ASCII);

    public static void main(String[] args) throws Exception {
        var ps = PrintInput.require("ps");
        var dir = Files.createTempDirectory("ps-afp-");
        var proof = dir.resolve("proof.afp");
        var page = dir.resolve("second.afp");
        try {
            AfpComposer.raster(proof, "FROMPS", ps.source(new ByteArrayInputStream(PROGRAM),72,72),300);
            try (var in = Files.newInputStream(proof)) {
                var report = JobComparison.compare(ps.source(new ByteArrayInputStream(PROGRAM),72,72),
                        new AfpPageReader().source(in),300);
                if (report.matches().size()!=2 || !report.identical()) throw new AssertionError(report);
            }
            AfpReprint.open(proof).page(2).write(page);
            if (AfpReprint.open(page).pages()!=1) throw new AssertionError("Expected one page");
            System.out.println("Two 300 dpi PostScript pages match their AFP proofs. Reprint verified.");
        } finally {
            Files.deleteIfExists(page);
            Files.deleteIfExists(proof);
            Files.deleteIfExists(dir);
        }
    }
}
