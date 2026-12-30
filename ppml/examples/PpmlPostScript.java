// SPDX-License-Identifier: MIT
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.raster.RasterPage;
import io.github.carstenartur.postscript.Interpreter;
import io.github.carstenartur.postscript.render.PostScriptSource;
import io.github.carstenartur.ppml.PpmlJob;
import io.github.carstenartur.ppml.PpmlRenderer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Optional JavaPostScript adapter and executable check using one shared Document Core. */
public final class PpmlPostScript implements PpmlRenderer.PostScript {
    @Override public DocumentJob.Source decode(byte[] data, double width, double height) {
        // A replay starts with a fresh instruction budget and no virtual file system.
        return receiver -> PostScriptSource.stream(new Interpreter(100_000),
                new ByteArrayInputStream(data), width, height).emit(receiver);
    }

    private static PpmlJob fixture(String ending) throws IOException {
        String xml = """
                <PPML xmlns="urn://www.podi.org/ppml/ppml3" Version="3.0">
                  <JOB><PAGE_DESIGN TrimBox="0 0 80 64"/>
                    <DOCUMENT><PAGE><MARK Position="5 7"><OBJECT Position="3 2">
                      <SOURCE Format="application/postscript" Dimensions="40 30">
                        <INTERNAL_DATA>1 0 0 setrgbcolor 2 2 18 10 rectfill %s</INTERNAL_DATA>
                      </SOURCE>
                    </OBJECT></MARK></PAGE></DOCUMENT>
                  </JOB>
                </PPML>
                """.formatted(ending);
        return PpmlJob.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    public static void main(String[] args) throws IOException {
        var renderer = new PpmlRenderer(144, new PpmlPostScript());
        var limits = DocumentJob.Limits.DEFAULT;
        DocumentJob.Target check = page -> {
            if (page.width() != 80 || page.height() != 64) throw new AssertionError("Page size");
            int[] pixels = RasterPage.render(page, 80, 64);
            // PPML and PostScript use lower-left coordinates. Raster rows start at the top.
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 80; x++) {
                    boolean inside = x >= 10 && x < 28 && y >= 43 && y < 53;
                    if (pixels[y * 80 + x] != (inside ? 0xffff0000 : 0xffffffff))
                        throw new AssertionError("Unexpected pixel at " + x + ", " + y);
                }
            }
        };
        for (String ending : new String[]{"showpage", ""}) {
            var usage = DocumentJob.run(fixture(ending).source(renderer), check, limits);
            if (usage.pages() != 1) throw new AssertionError("Page count");
        }
        var multiple = fixture("showpage showpage").source(renderer);
        try {
            DocumentJob.run(multiple, check, limits);
            throw new AssertionError("A multi-page resource was silently accepted");
        } catch (IOException expected) {
            String message = expected.getMessage();
            if (message == null || !message.contains("§7.14") || !message.contains("one page"))
                throw expected;
            System.out.println("Rejected multi-page resource " + message);
        }
        System.out.println("PPML and JavaPostScript placement checks passed");
    }
}
