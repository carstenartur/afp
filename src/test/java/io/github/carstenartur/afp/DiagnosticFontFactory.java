package io.github.carstenartur.afp;

/** Diagnostic substitutes only; never used for strict AFP resource resolution. */
final class DiagnosticFontFactory {
    private DiagnosticFontFactory() {}

    static io.github.carstenartur.afp.model.FontResource diagnosticFont(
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
