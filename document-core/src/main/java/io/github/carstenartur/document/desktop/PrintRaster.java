// SPDX-License-Identifier: MIT
package io.github.carstenartur.document.desktop;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.raster.RasterPage;
import java.awt.Color;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;

/** JVM host callbacks for bounded, white-backed sRGB comparison and print strips. */
public final class PrintRaster {
    private PrintRaster() {}

    public static int pixels(double points, int dpi) throws IOException {
        double n = points * dpi / 72;
        if (!(points > 0 && dpi >= 1 && dpi <= 1200 && n <= 16384))
            throw new IOException("Invalid or oversized print dimension");
        return Math.max(1, (int) Math.round(n));
    }

    public static RasterPage.BandReader bands(Page page, int width, int height, int rows) {
        return new RasterPage.BandReader(page, width, height, rows,
                (data,w,h) -> Jpeg.image(data,w,h,4_000_000).getRGB(0,0,w,h,null,0,w),
                (family,text,size,color,a,b,c,d,x,y) -> {
                    if (text.isEmpty()) return empty();
                    if (!(size > 0 && size <= 4096) || text.length() > 65536)
                        throw new IOException("Text raster limit");
                    var font = new Font(family, Font.PLAIN, 1).deriveFont((float) size);
                    if (font.canDisplayUpTo(text) != -1)
                        throw new IOException("Missing glyph for raster output");
                    var transform = new AffineTransform(a,b,c,d,x,y);
                    var layout = new TextLayout(text, font, new FontRenderContext(null, true, true));
                    var outline = layout.getOutline(transform);
                    var box = outline.getBounds2D();
                    if (!box.intersects(new Rectangle2D.Double(0,0,width,rows))) return empty();
                    int left = (int) Math.max(0, Math.floor(box.getMinX()));
                    int top = (int) Math.max(0, Math.floor(box.getMinY()));
                    int w = (int) Math.min(width, Math.ceil(box.getMaxX())) - left;
                    int h = (int) Math.min(rows, Math.ceil(box.getMaxY())) - top;
                    if (w <= 0 || h <= 0) return empty();
                    var image = new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                    var graphics = image.createGraphics();
                    try {
                        graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                        graphics.translate(-left,-top);
                        graphics.setColor(new Color(color, true));
                        graphics.fill(outline);
                    } finally {
                        graphics.dispose();
                    }
                    return new RasterPage.Tile(left,top,w,h,image.getRGB(0,0,w,h,null,0,w));
                });
    }

    private static RasterPage.Tile empty() { return new RasterPage.Tile(0,0,0,0,new int[0]); }
}
