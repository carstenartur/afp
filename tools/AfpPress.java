// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpGroups;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpPrintRecords;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.desktop.CmykPress;
import io.github.carstenartur.document.pdf.PressPdf;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Trusted local jobs. Supply the actual press condition and artwork geometry. */
public final class AfpPress {
    private AfpPress() {}

    private static byte[] resource(String name) throws IOException {
        try (var in = Files.newInputStream(Path.of(name))) {
            return in.readNBytes(16_777_217);
        }
    }

    public static void main(String[] args) throws IOException {
        if ((args.length != 9 && args.length != 10) || !(args[0].equals("x4") || args[0].equals("vt1")))
            throw new IllegalArgumentException("x4|vt1 job.afp output.pdf fallback.ttf press.icc title condition trimPt bleedPt [input.icc]");
        var source = Path.of(args[1]);
        var destination = Path.of(args[2]).toAbsolutePath();
        byte[] font = resource(args[3]);
        byte[] outputProfile = resource(args[4]);
        var press = new CmykPress(outputProfile);
        var settings = new PressPdf.Settings(args[5], args[6], Double.parseDouble(args[7]), Double.parseDouble(args[8]));
        var reader = new AfpPageReader(new FontResource("Monospaced", Charset.forName("IBM500"), 10, Map.of()));
        if (args.length == 10) {
            byte[] inputProfile = resource(args[9]);
            if (!java.util.Arrays.equals(inputProfile,outputProfile))
                throw new IllegalArgumentException("Preserving CMYK plates requires identical input and output profiles");
            // The CLI never displays the image. Avoid allocating an unused ICC preview.
        }
        var temporary = Files.createTempFile(destination.getParent(), ".press-", ".tmp");
        try {
            try (var output = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                if (args[0].equals("vt1")) {
                    AfpPrintRecords.write(source, reader, AfpResourceLibrary.EMPTY,
                            AfpGroups.Selection.NONE, Map.of(), press, settings, output, font, 512L << 20);
                } else {
                    try (var input = Files.newInputStream(source)) {
                        var pdf = press.x4(output, font, settings, 512L << 20);
                        DocumentJob.run(reader.source(input), pdf, DocumentJob.Limits.DEFAULT);
                    }
                }
            }
            Files.move(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
