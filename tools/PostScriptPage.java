import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.postscript.Interpreter;
import io.github.carstenartur.postscript.render.PdfRenderer;
import io.github.carstenartur.postscript.render.Viewport;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PostScriptPage {
    /** Exercise both writers with the same interpreted pages. */
    public static void main(String[] args) throws Exception {
        var pages =
                new Interpreter(100000)
                        .renderPages(
                                """
                                1 0 0 setrgbcolor 12 20 85 60 rectfill showpage
                                12 10 translate 1.5 0.8 scale 0 0 100 120 rectclip
                                0 0 1 setrgbcolor [6 2] 1 setdash 3 setlinewidth
                                0 5 moveto 60 120 90 40 130 60 curveto stroke showpage
                                """);
        if (pages.size() != 2) throw new AssertionError();
        byte[] profile = Files.readAllBytes(Path.of(args[0]));
        var dir = Path.of(args[1]);
        Files.write(
                dir.resolve("native.pdf"),
                PdfRenderer.pdfA2b(profile).renderPages(pages, new Viewport(0, 0, 180, 120)));
        try (var out = Files.newOutputStream(dir.resolve("bridge.pdf"))) {
            byte[] id = new byte[16];
            new java.security.SecureRandom().nextBytes(id);
            var doc = new PdfDocument(out, null, profile, id, 16777216);
            for (var page : pages) doc.accept(new io.github.carstenartur.postscript.render.PostScriptPage(page, 180, 120));
            doc.finish();
        }
    }
}
