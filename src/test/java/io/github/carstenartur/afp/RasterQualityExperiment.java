package io.github.carstenartur.afp;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import io.github.carstenartur.afp.render.RasterRenderSession;
import io.github.carstenartur.afp.render.PageModel;

/** Controlled text rendering hint experiment; no production defaults are changed. */
final class RasterQualityExperiment {
    private RasterQualityExperiment() {}

    enum Variant {
        DEFAULT, ANTIALIAS, FRACTIONAL, QUALITY;

        RasterRenderSession.TextQuality policy() {
            return RasterRenderSession.TextQuality.valueOf(name());
        }
    }

    static void writeVariants(PageModel page, Path directory, int pageNumber) throws IOException {
        for (Variant variant : Variant.values()) {
            var image = render(page, variant);
            String name = variant.name().toLowerCase(java.util.Locale.ROOT);
            if (!ImageIO.write(image, "png", directory.resolve(name + "-" + pageNumber + ".png").toFile()))
                throw new IOException("PNG writer unavailable");
        }
    }

    static BufferedImage render(PageModel page, Variant variant) throws IOException {
        BufferedImage[] result = new BufferedImage[1];
        new RasterRenderSession(4_000_000, variant.policy(), image -> result[0] = image)
                .render(page);
        // The session is discarded after one page; its buffer cannot be reused.
        return result[0];
    }
}
