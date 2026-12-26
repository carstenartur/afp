import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageRenderer;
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
        if (args.length < 3 || args.length > 4 || args.length == 4 && !"2b".equals(args[3]))
            throw new IllegalArgumentException("input.afp output.pdf fallback.ttf [2b]");
        var dest = Path.of(args[1]).toAbsolutePath();
        byte[] profile =
                args.length == 4 ? SrgbProfile.verified(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData()) : null;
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
                        Map.of(),
                        new DocumentLimits(100_000_000, 64_000_000, 8_000_000));
        Path tmp = Files.createTempFile(dest.getParent(), ".afp-export-", ".tmp");
        try {
            try (var in = Files.newInputStream(Path.of(args[0]));
                    var out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
                var pdf = new PdfDocument(out, font, profile, id, 512L << 20);
                reader.read(in, PageRenderer.to(pdf), AfpResourceLibrary.EMPTY, 0.4);
                pdf.finish();
            }
            Files.move(tmp, dest);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
