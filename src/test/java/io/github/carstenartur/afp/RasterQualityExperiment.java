package io.github.carstenartur.afp;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import io.github.carstenartur.afp.render.Java2DRenderer;
import io.github.carstenartur.afp.render.PageModel;

/** Controlled text rendering hint experiment; no production defaults are changed. */
final class RasterQualityExperiment {
    private RasterQualityExperiment() {}

    enum Variant {
        DEFAULT(false, false), ANTIALIAS(true, false),
        FRACTIONAL(false, true), QUALITY(true, true);

        private final boolean antialias;
        private final boolean fractional;

        Variant(boolean antialias, boolean fractional) {
            this.antialias = antialias;
            this.fractional = fractional;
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
        double width = Math.ceil(page.width()), height = Math.ceil(page.height());
        if (width > 4_000_000 || height > 4_000_000 || width * height > 4_000_000)
            throw new IOException("Experiment pixel limit exceeded");
        var image = new BufferedImage((int) width, (int) height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            if (variant.antialias)
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (variant.fractional)
                graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            new Java2DRenderer(graphics).render(page);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
