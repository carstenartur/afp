import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.RasterRenderSession;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Compare a strict AFP rendering to Poppler's 72 dpi raster of the companion FOP PDF. */
public class StockCheck {
    public static void main(String[] args) throws IOException {
        var root = Path.of(args[0]);
        int[][] sizes = {{288, 432}, {360, 216}};
        int[] count = {0};
        var session = new RasterRenderSession(150_000, image -> {
            int index = count[0]++;
            if (index >= sizes.length) throw new IOException("Unexpected extra page");
            var expected = ImageIO.read(root.resolve("ref-" + (index + 1) + ".png").toFile());
            int width = sizes[index][0], height = sizes[index][1];
            if (image.getWidth() != width || image.getHeight() != height
                    || expected.getWidth() != width || expected.getHeight() != height)
                throw new IOException("Page dimensions changed on page " + (index + 1));
            int ink = 0, differences = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean black = (expected.getRGB(x, y) & 255) < 128;
                    if (black) ink++;
                    int argb = image.getRGB(x, y);
                    int darkness = (argb >>> 24) * (255 - (argb & 255)) / 255;
                    if (black != (darkness >= 128)) differences++;
                }
            }
            System.out.printf("Page %d: ink=%d differing pixels=%d%n", index + 1, ink, differences);
            if (ink == 0 || differences != 0) throw new IOException("Frame mismatch");
        });
        try (var in = Files.newInputStream(root.resolve("test.afp"))) {
            new AfpPageReader().read(in, session);
        }
        if (count[0] != sizes.length) throw new IOException("Incomplete document");
    }
}
