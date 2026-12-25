package io.github.carstenartur.afp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ExternalAfpProbeTest {
    @Test void inspectExternalDocument() throws IOException {
        String source = System.getProperty("afp.external.file");
        assumeTrue(source != null && !source.isBlank());
        Path file = Path.of(source);
        if (Files.size(file) > 64L * 1024 * 1024) throw new IOException("Probe file too large");
        var fields = new java.util.TreeMap<Integer, Integer>();
        try (var input = Files.newInputStream(file)) {
            StructuredField field;
            while ((field = StructuredField.read(input)) != null) {
                fields.merge(field.identifier(), 1, Integer::sum);
                if (Boolean.getBoolean("afp.external.generatedDiagnostics")
                        && (field.identifier() == 0xd3ab8a || field.identifier() == 0xd3b19b))
                    System.out.printf(java.util.Locale.ROOT, "AFP descriptor=%06x hex=%s%n",
                            field.identifier(), java.util.HexFormat.of().formatHex(field.body()));
            }
        }
        fields.forEach((id, count) -> System.out.printf(java.util.Locale.ROOT,
                "AFP field=%06x count=%d%n", id, count));
        int[] pages = {0};
        boolean assertFopBasic = Boolean.getBoolean("afp.external.assertFopBasic");
        try (var input = Files.newInputStream(file)) {
            AfpPageReader reader = new AfpPageReader();
            if (Boolean.getBoolean("afp.external.diagnosticFonts")) {
                var charset = java.nio.charset.Charset.forName("IBM500");
                var first = diagnosticFont(charset, 12);
                var second = diagnosticFont(charset, 10);
                reader = new AfpPageReader(first, java.util.Map.of(), java.util.Map.of(
                        "C0H200B0/T1V10500", first, "C0H20000/T1V10500", second));
                System.out.println("AFP diagnostic substitute AWT fonts, approximate advances and unverified code page; not conformance evidence");
            }
            String rasterDirectory = System.getProperty("afp.external.rasterDirectory");
            io.github.carstenartur.afp.render.RasterRenderSession raster = rasterDirectory != null && assertFopBasic
                    ? new io.github.carstenartur.afp.render.RasterRenderSession(4_000_000, image -> {
                        Path directory = Path.of(rasterDirectory);
                        Files.createDirectories(directory);
                        if (!javax.imageio.ImageIO.write(image, "png", directory.resolve("page-" + pages[0] + ".png").toFile()))
                            throw new IOException("PNG writer unavailable");
                    }) : null;
            reader.read(input, page -> {
                pages[0]++;
                if (raster != null) {
                    raster.render(page);
                    for (String variant : java.util.List.of("antialias", "fractional", "quality")) {
                        var image = new java.awt.image.BufferedImage((int) Math.ceil(page.width()),
                                (int) Math.ceil(page.height()), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        var graphics = image.createGraphics();
                        try {
                            if (!variant.equals("fractional")) graphics.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                                    java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                            if (!variant.equals("antialias")) graphics.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS,
                                    java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                            new io.github.carstenartur.afp.render.Java2DRenderer(graphics).render(page);
                        } finally {
                            graphics.dispose();
                        }
                        if (!javax.imageio.ImageIO.write(image, "png", Path.of(rasterDirectory,
                                variant + "-" + pages[0] + ".png").toFile()))
                            throw new IOException("PNG writer unavailable");
                    }
                }
                String svgDirectory = System.getProperty("afp.external.svgDirectory");
                if (svgDirectory != null && assertFopBasic) {
                    Path directory = Path.of(svgDirectory);
                    Files.createDirectories(directory);
                    try (var writer = Files.newBufferedWriter(directory.resolve("page-" + pages[0] + ".svg"))) {
                        new io.github.carstenartur.afp.render.SvgRenderer(writer).render(page);
                    }
                }
                if (assertFopBasic) {
                org.junit.jupiter.api.Assertions.assertEquals(595.276, page.width(), 0.6, "A4 width in points");
                org.junit.jupiter.api.Assertions.assertEquals(841.890, page.height(), 0.6, "A4 height in points");
                var words = new java.util.ArrayList<String>();
                for (var mark : page.marks()) {
                    var base = mark instanceof io.github.carstenartur.afp.render.PageModel.Positioned positioned ? positioned.mark() : mark;
                    if (base instanceof io.github.carstenartur.afp.render.PageModel.Text text) words.add(text.value());
                }
                String actual = String.join(" ", words).replaceAll("\\s+", " ");
                switch (pages[0]) {
                    case 1 -> {
                        org.junit.jupiter.api.Assertions.assertTrue(actual.contains("AFP interoperability reference"), actual);
                        org.junit.jupiter.api.Assertions.assertTrue(actual.contains("Invoice 001 - quantity 2 - amount 12.34"), actual);
                    }
                    case 2 -> org.junit.jupiter.api.Assertions.assertTrue(actual.contains("Second page"), actual);
                    default -> org.junit.jupiter.api.Assertions.fail("Unexpected page " + pages[0]);
                }
                }
                if (Boolean.getBoolean("afp.external.generatedDiagnostics")) {
                    System.out.printf(java.util.Locale.ROOT,
                            "AFP page=%d width=%.3f height=%.3f marks=%d%n",
                            pages[0], page.width(), page.height(), page.marks().size());
                    for (var mark : page.marks()) {
                        var base = mark instanceof io.github.carstenartur.afp.render.PageModel.Positioned positioned
                                ? positioned.mark() : mark;
                        if (base instanceof io.github.carstenartur.afp.render.PageModel.Text text)
                            System.out.printf(java.util.Locale.ROOT,
                                    "AFP text x=%.3f y=%.3f size=%.3f value=%s%n",
                                    text.x(), text.y(), text.size(), text.value());
                    }
                }
            });
            System.out.println("AFP semantic status=accepted pages=" + pages[0]);
            if (assertFopBasic) org.junit.jupiter.api.Assertions.assertEquals(2, pages[0]);
        } catch (IOException e) {
            System.out.println("AFP semantic status=rejected pages=" + pages[0]
                    + " exception=" + e.getClass().getSimpleName());
            throw e;
        }
    }
    private static io.github.carstenartur.afp.model.FontResource diagnosticFont(
            java.nio.charset.Charset charset, int size) {
        String family = System.getProperty("afp.external.diagnosticFamily", "SansSerif");
        var font = new java.awt.Font(family, java.awt.Font.PLAIN, size);
        System.out.println("AFP diagnostic requested family=" + family + " resolved=" + font.getFamily(java.util.Locale.ROOT));
        var context = new java.awt.font.FontRenderContext(null, true, true);
        var advances = new java.util.HashMap<Integer, Double>();
        for (int value = 0; value < 256; value++) {
            String glyph = new String(new byte[] {(byte) value}, charset);
            if (glyph.codePointCount(0, glyph.length()) == 1) {
                int cp = glyph.codePointAt(0);
                if (!Character.isISOControl(cp) && font.canDisplay(cp))
                    advances.put(cp, font.getStringBounds(glyph, context).getWidth());
            }
        }
        return new io.github.carstenartur.afp.model.FontResource(font.getFamily(java.util.Locale.ROOT), charset, size, advances);
    }
}
