// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.imageio.AfpImageReader;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

/** Independent FOP job and PDF raster produced by tools/check-stock.sh. */
public final class FopCheck {
    public static void main(String[] args) throws IOException {
        var path = Path.of(args[0]);
        try (var stream = new FileImageInputStream(path.toFile()); var source = Files.newInputStream(path)) {
            var reader = (AfpImageReader) ImageIO.getImageReaders(stream).next();
            try {
                reader.setInput(stream);
                if (reader.getNumImages(true) != 2) throw new IOException("Expected two FOP pages");
                int[] count = {0};
                new AfpPageReader().source(source).emit(page -> {
                    int i = count[0]++;
                    var view = reader.read(i);
                    var reference = ImageIO.read(path.resolveSibling("ref-" + (i + 1) + ".png").toFile());
                    int w = reference.getWidth(), h = reference.getHeight();
                    if (view.getWidth() != w || view.getHeight() != h)
                        throw new IOException("Page dimensions differ from PDF");
                    int[] ink = {0};
                    new PrintRaster.Session().read(page, w, h, 64, (top, rows, pixels) -> {
                        for (int y = 0; y < rows; y++) for (int x = 0; x < w; x++) {
                            int color = view.getRGB(x, y + top);
                            if (color != pixels[y * w + x]) throw new IOException("Different AFP pixels");
                            if ((color & 255) < 128 && (reference.getRGB(x, y + top) & 255) < 128) ink[0]++;
                        }
                    });
                    if (ink[0] == 0) throw new IOException("Missing FOP frame");
                    var output = new ByteArrayOutputStream();
                    if (!ImageIO.write(view, "AFP", output)) throw new IOException("Missing writer");
                    var copy = ImageIO.read(new ByteArrayInputStream(output.toByteArray()));
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                        if (copy.getRGB(x,y) != view.getRGB(x,y)) throw new IOException("Raster round trip changed");
                    System.out.printf("FOP page %d, %d x %d pixels preserved%n", i + 1, w, h);
                });
                if (count[0] != 2) throw new IOException("Incorrect FOP page count");
            } finally { reader.dispose(); }
        }
    }
}
