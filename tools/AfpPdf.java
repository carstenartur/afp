import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.pdf.PdfDocument;

import io.github.carstenartur.document.desktop.SrgbProfile;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.BufferedOutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Local export example for trusted fixtures. Never replace an existing file. */
public class AfpPdf {
    public static void main(String[] args) throws Exception {
        if (args.length < 3)
            throw new IllegalArgumentException("input.afp output.pdf fallback.ttf [2b] [--font NAME=CHARSET ...]");
        boolean archival = args.length >= 4 && "2b".equals(args[3]);
        var named = new java.util.HashMap<String, FontResource>();
        for (int i = archival ? 4 : 3; i < args.length; i += 2) {
            if (!"--font".equals(args[i]) || i + 1 >= args.length)
                throw new IllegalArgumentException("Expected --font NAME=CHARSET");
            var spec = args[i + 1].split("=", -1);
            if (spec.length != 2 || spec[0].isBlank() || spec[1].isBlank())
                throw new IllegalArgumentException("Expected NAME=CHARSET");
            var mapping = new FontResource("Monospaced", Charset.forName(spec[1]), 10, Map.of());
            if (named.putIfAbsent(spec[0], mapping) != null)
                throw new IllegalArgumentException("Duplicate font mapping");
        }
        var dest = Path.of(args[1]).toAbsolutePath();
        byte[] profile =
                archival ? SrgbProfile.verified(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData()) : null;
        byte[] font;
        try (var in = Files.newInputStream(Path.of(args[2]))) {
            font = in.readNBytes(16777217);
        }
        byte[] id = new byte[16];
        new java.security.SecureRandom().nextBytes(id);
        var fallback = new FontResource("Monospaced", Charset.forName("IBM500"), 10, Map.of());
        var reader =
                new AfpPageReader(
                        fallback,
                        Map.of(),
                        named,
                        new DocumentLimits(100_000_000, 64_000_000, 8_000_000));
        Path tmp = Files.createTempFile(dest.getParent(), ".afp-export-", ".tmp");
        try {
            try (var in = Files.newInputStream(Path.of(args[0]));
                    var out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
                var pdf = new PdfDocument(out, font, profile, id, 512L << 20);
                DocumentJob.run(reader.source(in,AfpResourceLibrary.EMPTY,0.4),pdf,DocumentJob.Limits.DEFAULT);
            }
            Files.move(tmp, dest);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
