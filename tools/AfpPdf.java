// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpMetadataExport;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.NopDecoder;
import io.github.carstenartur.afp.NopProfile;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.pdf.PdfDocument;

import io.github.carstenartur.document.desktop.SrgbProfile;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.BufferedOutputStream;
import java.nio.channels.Channels;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Local export example for trusted fixtures. Never replace an existing file. */
public class AfpPdf {
    public static void main(String[] args) throws Exception {
        if (args.length < 3)
            throw new IllegalArgumentException("input.afp output.pdf fallback.ttf [2b] [--font NAME=CHARSET ...] "
                    + "[--metadata [--nop-profile FILE]]");
        boolean archival = args.length >= 4 && "2b".equals(args[3]);
        boolean metadata = false;
        Path nopProfile = null;
        var named = new java.util.HashMap<String, FontResource>();
        for (int i = archival ? 4 : 3; i < args.length; i++) {
            if ("--metadata".equals(args[i])) {
                if (metadata) throw new IllegalArgumentException("Duplicate --metadata");
                metadata = true;
                continue;
            }
            if ("--nop-profile".equals(args[i])) {
                if (nopProfile != null || i + 1 >= args.length || args[i+1].startsWith("--"))
                    throw new IllegalArgumentException("Expected one --nop-profile FILE");
                nopProfile = Path.of(args[++i]);
                continue;
            }
            if (!"--font".equals(args[i]) || i + 1 >= args.length)
                throw new IllegalArgumentException("Expected --font NAME=CHARSET or --metadata [--nop-profile FILE]");
            var spec = args[++i].split("=", -1);
            if (spec.length != 2 || spec[0].isBlank() || spec[1].isBlank())
                throw new IllegalArgumentException("Expected NAME=CHARSET");
            var mapping = new FontResource("Monospaced", Charset.forName(spec[1]), 10, Map.of());
            if (named.putIfAbsent(spec[0], mapping) != null)
                throw new IllegalArgumentException("Duplicate font mapping");
        }
        List<NopDecoder> decoders = List.of();
        if (nopProfile != null) {
            if (!metadata) throw new IllegalArgumentException("--nop-profile requires --metadata");
            try (var input = Files.newInputStream(nopProfile)) {
                decoders = List.of(NopProfile.load(input).decoder());
            }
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
            try (var channel = Files.newByteChannel(Path.of(args[0]));
                    var out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
                var in = Channels.newInputStream(channel);
                String description = null;
                if (metadata) {
                    description = AfpMetadataExport.json(in, fallback.charset(), decoders,
                            PdfDocument.MAX_DESCRIPTION_CHARS);
                    channel.position(0);
                }
                var pdf = new PdfDocument(out, font, profile, id, 512L << 20, description);
                DocumentJob.run(reader.source(in,AfpResourceLibrary.EMPTY,0.4),pdf,DocumentJob.Limits.DEFAULT);
            }
            Files.move(tmp, dest);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
