// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.AfpRasterWriter.Compression;
import io.github.carstenartur.afp.imageio.AfpImageWriteParam.PixelFormat;
import java.awt.Rectangle;
import java.awt.color.ColorSpace;
import javax.imageio.ImageWriteParam;
import java.awt.image.*;
import javax.imageio.IIOException;

/** Request only a sampled scanline at a time, including on tiled RenderedImage sources. */
final class Samples {
    private final RenderedImage input;
    private final ColorModel colors;
    private final PixelFormat format;
    final Compression compression;
    final float quality;

    Samples(RenderedImage input, AfpImageWriteParam param) throws IIOException {
        this.input = input;
        colors = input.getColorModel();
        if (colors == null) throw new IIOException("A colour model is required");
        boolean explicit = param.getCompressionMode() == ImageWriteParam.MODE_EXPLICIT;
        String encoding = explicit ? param.getCompressionType() : "None";
        if (encoding == null) throw new IIOException("Select an AFP compression type");
        compression = switch (encoding) {
            case "None" -> Compression.NONE;
            case "JPEG" -> Compression.JPEG;
            case "CCITT T.6" -> Compression.CCITT_T6;
            default -> throw new IIOException("Unsupported compression");
        };
        quality = explicit ? param.getCompressionQuality() : 1;
        if (!Float.isFinite(quality)) throw new IIOException("Invalid quality");
        var chosen = param.getPixelFormat();
        boolean cmyk = colors.getColorSpace().getType() == ColorSpace.TYPE_CMYK;
        if (chosen == PixelFormat.AUTO) {
            if (cmyk) chosen = PixelFormat.CMYK;
            else if (compression == Compression.CCITT_T6) chosen = PixelFormat.MONOCHROME;
            else if (colors instanceof IndexColorModel palette && palette.getMapSize() == 2
                    && compression != Compression.JPEG
                    && ((palette.getRGB(0) == -1 && palette.getRGB(1) == 0xff000000)
                    || (palette.getRGB(1) == -1 && palette.getRGB(0) == 0xff000000)))
                chosen = PixelFormat.MONOCHROME;
            else if (colors.getColorSpace().getType() == ColorSpace.TYPE_GRAY && !colors.hasAlpha())
                chosen = PixelFormat.GRAY;
            else chosen = PixelFormat.RGB;
        }
        format = chosen;
        if (format == PixelFormat.CMYK && (!cmyk || colors.hasAlpha() || !(colors instanceof ComponentColorModel)
                || colors.getTransferType() != DataBuffer.TYPE_BYTE
                || !java.util.Arrays.equals(colors.getComponentSize(), new int[]{8,8,8,8})))
            throw new IIOException("CMYK requires four opaque eight-bit process channels");
        if (compression == Compression.CCITT_T6 && format != PixelFormat.MONOCHROME
                || compression == Compression.JPEG && format != PixelFormat.RGB && format != PixelFormat.GRAY)
            throw new IIOException("Unsupported AFP compression and colour combination");
    }

    BufferedImage copy(int x, int y, int dx, int dy, int width, int height) {
        var band = switch (format) {
            case MONOCHROME -> new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);
            case GRAY -> new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
            case CMYK -> new BufferedImage(colors, colors.createCompatibleWritableRaster(width, height), false, null);
            default -> new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        };
        boolean preserveGray = format == PixelFormat.GRAY && colors.getNumComponents() == 1
                && colors.getComponentSize(0) == 8 && colors.getColorSpace().getType() == ColorSpace.TYPE_GRAY;
        Object value = null;
        for (int r = 0; r < height; r++) {
            int row = y + r * dy;
            var line = input.getData(new Rectangle(x, row, (width - 1) * dx + 1, 1));
            for (int c = 0; c < width; c++) {
                value = line.getDataElements(x + c * dx, row, value);
                if (format == PixelFormat.CMYK) {
                    band.getRaster().setDataElements(c, r, value);
                } else if (preserveGray) {
                    band.getRaster().setSample(c, r, 0, line.getSample(x + c * dx, row, 0));
                } else {
                    int rgb = onWhite(colors.getRGB(value));
                    if (format == PixelFormat.RGB) band.setRGB(c, r, rgb);
                    else {
                        int gray = (77 * ((rgb >>> 16) & 255) + 150 * ((rgb >>> 8) & 255)
                                + 29 * (rgb & 255) + 128) >>> 8;
                        band.getRaster().setSample(c, r, 0, format == PixelFormat.GRAY ? gray : gray >>> 7);
                    }
                }
            }
        }
        return band;
    }

    private static int onWhite(int argb) {
        int a = argb >>> 24;
        if (a == 255) return argb;
        int result = 255;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int channel = (argb >>> shift) & 255;
            result = (result << 8) | (255 - a + (channel * a + 127) / 255);
        }
        return result;
    }
}
