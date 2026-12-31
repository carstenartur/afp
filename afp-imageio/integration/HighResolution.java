// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.imageio.AfpImageWriteParam;
import io.github.carstenartur.afp.imageio.AfpImageWriter;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Write two 600 dpi A4 pages in a small heap, including one 104 MB uncompressed RGB page. */
public final class HighResolution {
    public static void main(String[] args) throws Exception {
        var bitmap = new BufferedImage(4961, 7016, BufferedImage.TYPE_BYTE_BINARY);
        var pen = bitmap.createGraphics();
        try { pen.fillRect(50, 50, 4861, 6916); }
        finally { pen.dispose(); }
        var image = new IIOImage(bitmap, null, null);
        var writer = (AfpImageWriter) ImageIO.getImageWritersByFormatName("AFP").next();
        try (var stream = new MemoryCacheImageOutputStream(OutputStream.nullOutputStream())) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            var param = writer.getDefaultWriteParam();
            param.setDpi(600);
            param.setPixelFormat(AfpImageWriteParam.PixelFormat.RGB);
            writer.writeToSequence(image, param);
            long rgb = stream.getStreamPosition();
            if (rgb <= 3L * 4961 * 7016 || stream.getFlushedPosition() < rgb - 32)
                throw new AssertionError("RGB stream was truncated or buffered until the end");
            param.setPixelFormat(AfpImageWriteParam.PixelFormat.AUTO);
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionType("CCITT T.6");
            writer.writeToSequence(image, param);
            writer.endWriteSequence();
            long fax = stream.getStreamPosition() - rgb;
            if (fax >= rgb / 100 || fax < 1000) throw new AssertionError("Unexpected Group 4 size");
            System.out.printf("600 dpi A4 stream in bytes, RGB %d, bilevel Group 4 %d%n", rgb, fax);
        } finally { writer.dispose(); }
    }
}
