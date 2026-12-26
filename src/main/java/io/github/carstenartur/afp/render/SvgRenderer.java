package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.io.Writer;

/** JVM SVG backend using ImageIO to encode raster marks. */
public final class SvgRenderer implements PageRenderer {
    private final SvgWriter writer;

    public SvgRenderer(Writer output) {
        writer=new SvgWriter(output,RasterImages::png);
    }

    @Override public void render(PageModel page) throws IOException {
        writer.render(page);
    }
}
