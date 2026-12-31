// SPDX-License-Identifier: MIT
import com.photographer.focusstack.analysis.service.ImageJStackMerger;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/** Compare the real Photographer focus merger on RGB frames stored as AFP and as PNG. */
public final class PhotographerCheck {
    private static BufferedImage frame(String type, boolean left) throws IOException {
        var image = new BufferedImage(121, 145, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            boolean sharp = (x < 60) == left;
            image.setRGB(x, y, sharp ? ((x ^ y) % 4 < 2 ? 0x104080 : 0xf0f0f0) : 0x777777);
        }
        var encoded = new ByteArrayOutputStream();
        if (!ImageIO.write(image, type, encoded)) throw new IOException("Missing " + type);
        var frame = ImageIO.read(new ByteArrayInputStream(encoded.toByteArray()));
        if (frame == null) throw new IOException("Missing reader for " + type);
        return frame;
    }

    private static int[] merge(String format) throws IOException {
        var merger = new ImageJStackMerger();
        // The byte-array overload uses ImageJ ByteProcessor for grayscale.
        // Photographer's decoded-image path accepts RGB and ARGB frames.
        var result = merger.mergeImages(List.of(frame(format, true), frame(format, false)));
        if (result == null || result.getWidth() != 121 || result.getHeight() != 145)
            throw new IOException("Unexpected Photographer output");
        return result.getRGB(0, 0, 121, 145, null, 0, 121);
    }

    public static void main(String[] args) throws IOException {
        var reference = merge("PNG");
        if (Arrays.stream(reference).distinct().count() < 2 || !Arrays.equals(reference, merge("AFP")))
            throw new AssertionError("Focus stack changed");
        System.out.println("Photographer output matches the PNG stack for all " + reference.length + " pixels");
    }
}
