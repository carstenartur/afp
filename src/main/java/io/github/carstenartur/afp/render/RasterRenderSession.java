package io.github.carstenartur.afp.render;

import java.awt.AlphaComposite;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;

/** Sequential raster output at 72 dpi. Not thread-safe or reentrant. */
public final class RasterRenderSession implements PageRenderer {
    @FunctionalInterface
    public interface Receiver {
        /** Borrowed image: consume synchronously or copy before retaining. */
        void accept(BufferedImage image) throws IOException;
    }

    /** Explicit text rendering policy; DEFAULT preserves existing device defaults. */
    public enum TextQuality {
        DEFAULT, ANTIALIAS, FRACTIONAL, QUALITY;

        void apply(java.awt.Graphics2D graphics) {
            if (this == ANTIALIAS || this == QUALITY)
                graphics.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (this == FRACTIONAL || this == QUALITY)
                graphics.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS,
                        java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        }
    }

    private final TextQuality textQuality;
    private final Receiver receiver;
    private final long maxPixels;
    private final Java2DRenderer.PhotoCache photos=new Java2DRenderer.PhotoCache();
    private BufferedImage buffer;
    private boolean active;

    public RasterRenderSession(long maxPixels, Receiver receiver) {
        this(maxPixels, TextQuality.DEFAULT, receiver);
    }

    public RasterRenderSession(long maxPixels, TextQuality textQuality, Receiver receiver) {
        this.textQuality = Objects.requireNonNull(textQuality);
        if (maxPixels <= 0) throw new IllegalArgumentException("Invalid pixel limit");
        this.maxPixels = maxPixels;
        this.receiver = Objects.requireNonNull(receiver);
    }

    @Override public void render(PageModel page) throws IOException {
        if (active) throw new IOException("Reentrant raster rendering");
        active = true;
        try {
            int width = dimension(page.width()), height = dimension(page.height());
            if ((long) width * height > Math.min(maxPixels, Integer.MAX_VALUE - 8L))
                throw new IOException("Raster pixel limit exceeded");
            if (buffer == null || buffer.getWidth() != width || buffer.getHeight() != height)
                buffer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            var graphics = buffer.createGraphics();
            try {
                graphics.setComposite(AlphaComposite.Clear);
                graphics.fillRect(0, 0, width, height);
                graphics.setComposite(AlphaComposite.SrcOver);
                textQuality.apply(graphics);
                new Java2DRenderer(graphics,photos).render(page);
            } finally {
                graphics.dispose();
            }
            receiver.accept(buffer);
        } finally {
            active = false;
        }
    }

    private static int dimension(double points) throws IOException {
        if (!Double.isFinite(points) || points <= 0 || points > Integer.MAX_VALUE)
            throw new IOException("Invalid raster dimension");
        return (int) Math.ceil(points);
    }
}
