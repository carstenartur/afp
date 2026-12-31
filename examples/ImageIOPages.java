// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.imageio.AfpImageReader;
import io.github.carstenartur.afp.imageio.AfpImageWriter;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.stream.FileImageOutputStream;

/** Generate two raster pages and save a PNG preview of the second page. */
public final class ImageIOPages {
    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("Expected a new work directory");
        var dir = Files.createDirectory(Path.of(args[0]));
        var job = dir.resolve("sheets.afp").toFile();
        var writer = (AfpImageWriter) ImageIO.getImageWritersByFormatName("AFP").next();
        try (var out = new FileImageOutputStream(job)) {
            writer.setOutput(out);
            var options = writer.getDefaultWriteParam();
            options.setDpi(300);
            options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            options.setCompressionType("CCITT T.6");
            writer.prepareWriteSequence(null);
            for (int number = 1; number <= 2; number++) {
                var image = new BufferedImage(600, 300, BufferedImage.TYPE_BYTE_BINARY);
                var g = image.createGraphics();
                try {
                    g.setColor(java.awt.Color.WHITE);
                    g.fillRect(0, 0, 600, 300);
                    g.setColor(java.awt.Color.BLACK);
                    g.fillRect(20, 20, number * 80, 10);
                    g.setFont(new java.awt.Font("SansSerif", 0, 60));
                    g.drawString("Page " + number, 20, 155);
                } finally { g.dispose(); }
                writer.writeToSequence(new IIOImage(image, null, null), options);
            }
            writer.endWriteSequence();
        } finally { writer.dispose(); }

        var first = ImageIO.read(job);
        if (first.getWidth() != 144 || first.getHeight() != 72) throw new IOException("Wrong page size");
        try (var in = new FileImageInputStream(job)) {
            var reader = (AfpImageReader) ImageIO.getImageReaders(in).next();
            try {
                reader.setInput(in);
                if (reader.getNumImages(true) != 2) throw new IOException("Missing page");
                var options = reader.getDefaultReadParam();
                options.setDpi(300);
                var page = reader.read(1, options);
                if (page.getRGB(150,25) != 0xff000000 || page.getWidth() != 600 || page.getHeight() != 300)
                    throw new IOException("Wrong page or resolution");
                if (!ImageIO.write(page, "PNG", dir.resolve("page-2.png").toFile()))
                    throw new IOException("Missing PNG writer");
            } finally { reader.dispose(); }
        }
        System.out.println("Verified two 2 x 1 inch pages at 300 dpi");
    }
}
