// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.util.Locale;
import javax.imageio.ImageWriteParam;

/** DPI sets the physical dimensions of the sampled output. No automatic scaling. */
public final class AfpImageWriteParam extends ImageWriteParam {
    private int dpi = 72;

    /** AUTO preserves one-bit black and white, grayscale and opaque eight-bit CMYK. */
    public enum PixelFormat { AUTO, MONOCHROME, GRAY, RGB, CMYK }
    private PixelFormat format = PixelFormat.AUTO;

    public AfpImageWriteParam() {
        super(Locale.ROOT);
        canWriteCompressed = true;
        compressionTypes = new String[]{"None", "CCITT T.6", "JPEG"};
        compressionMode = MODE_DISABLED;
    }

    public PixelFormat getPixelFormat() { return format; }
    public void setPixelFormat(PixelFormat format) { this.format = java.util.Objects.requireNonNull(format); }

    @Override public boolean isCompressionLossless() {
        if (getCompressionType() == null) throw new IllegalStateException("Select a compression type");
        return !"JPEG".equals(getCompressionType());
    }

    @Override public void unsetCompression() {
        super.unsetCompression();
        compressionQuality = 0.9f;
    }

    public int getDpi() { return dpi; }

    public void setDpi(int value) {
        if (value < 1 || value > 1200) throw new IllegalArgumentException("Expected 1 to 1200 dpi");
        dpi = value;
    }
}
