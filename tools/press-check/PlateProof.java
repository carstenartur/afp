// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.desktop.CmykPress;
import io.github.carstenartur.document.pdf.PdfRecord;
import io.github.carstenartur.document.pdf.PressPdf;
import io.github.carstenartur.document.raster.PortableJpegDecoder;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** Private helper for plates.py. Input is a fresh temporary directory with pinned fixtures. */
public final class PlateProof {
    private static final int WIDTH = 711, HEIGHT = 497;
    private static final String CHANNELS = "CMYK";

    private PlateProof() {}

    // Decode the four independently split, unassembled JPEG planes. Use the same
    // IDCT as the reader so that the comparison can be bit-exact at both boundaries.
    private static byte[][] reference(Path work) throws IOException {
        var planes = new byte[4][];
        for (int c = 0; c < 4; c++) {
            var name = CHANNELS.charAt(c);
            var jpeg = Files.readAllBytes(work.resolve(name + ".jpg"));
            planes[c] = new PortableJpegDecoder().decode(jpeg, WIDTH, HEIGHT, 1, 0);
            Files.write(work.resolve(name + ".raw"), planes[c], StandardOpenOption.CREATE_NEW);
        }
        return planes;
    }

    private static void compare(PageModel.Image image, byte[][] reference) throws IOException {
        if (!image.hasCmyk() || image.pixelWidth() != WIDTH || image.pixelHeight() != HEIGHT)
            throw new IOException("Missing or incorrectly sized process planes");
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            int pixel = image.ink(i);
            for (int c = 0; c < 4; c++) {
                int expected = reference[c][i] & 255;
                int actual = (pixel >>> (24 - 8 * c)) & 255;
                if (actual != expected)
                    throw new IOException("Assembly changed " + CHANNELS.charAt(c)
                            + " at (" + i % WIDTH + "," + i / WIDTH + ") from " + expected + " to " + actual);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        var work = Path.of(args[0]);
        var profile = Files.readAllBytes(work.resolve("press.icc"));
        var planes = reference(work);
        var press = new CmykPress(profile);
        var settings = new PressPdf.Settings("CMYK channel proof", "FOGRA39L coated", 0, 0);
        for (boolean tagged : new boolean[]{false, true}) {
            var reader = new AfpPageReader();
            if (tagged) reader = reader.withCmykProfile(profile);
            PageModel.Image image;
            try (var input = Files.newInputStream(work.resolve("bim.afp"))) {
                image = reader.readImage(input);
            }
            if (tagged != (image.sourceProfile() != null)
                    || tagged && !image.sourceProfile().matches(profile))
                throw new IOException("Unexpected source profile");
            compare(image, planes);
            System.out.printf("Assembly source=%s exact channels=%d%n",
                    tagged ? "FOGRA39L" : "unprofiled", WIDTH * HEIGHT * 4);
            var page = new DocumentPage(new PageModel(WIDTH, HEIGHT,
                    List.of(image.placed(0, 0, WIDTH, HEIGHT))));
            for (boolean vt : new boolean[]{false, true}) {
                var dest = work.resolve((vt ? "vt1" : "x4") + (tagged ? "-icc" : "") + ".pdf");
                try (var out = new BufferedOutputStream(Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW))) {
                    var pdf = vt
                            ? press.vt1(out, null, settings, 16L << 20, List.of(new PdfRecord(1, 1, 1, Map.of())))
                            : press.x4(out, null, settings, 16L << 20);
                    DocumentJob.run(sink -> sink.accept(page), pdf, DocumentJob.Limits.DEFAULT);
                }
            }
        }
    }
}
