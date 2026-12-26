import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.postscript.GraphicsModel;
import io.github.carstenartur.postscript.GraphicsModel.Matrix;
import io.github.carstenartur.postscript.Interpreter;
import io.github.carstenartur.postscript.render.PdfRenderer;
import io.github.carstenartur.postscript.render.Viewport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Optional JavaPostScript vector bridge, outside the AFP runtime classpath. */
public record PostScriptPage(GraphicsModel.Page model, double width, double height)
        implements Page {
    private static Shape shape(List<GraphicsModel.Segment> path, Matrix m) {
        return pen ->
                GraphicsModel.traverse(
                        path,
                        new GraphicsModel.PathSink() {
                            public void move(double x, double y) {
                                var p = m.apply(x, y);
                                pen.move(p.x(), p.y());
                            }

                            public void line(double x, double y) {
                                var p = m.apply(x, y);
                                pen.line(p.x(), p.y());
                            }

                            public void curve(
                                    double a, double b, double c, double d, double x, double y) {
                                var p = m.apply(a, b);
                                var q = m.apply(c, d);
                                var r = m.apply(x, y);
                                pen.curve(p.x(), p.y(), q.x(), q.y(), r.x(), r.y());
                            }

                            public void close() {
                                pen.close();
                            }
                        });
    }

    private static int channel(double v) {
        return (int) Math.round(v * 255);
    }

    @Override
    public void replay(Canvas canvas) throws IOException {
        if (model.sides() != GraphicsModel.Sides.UNSPECIFIED)
            throw new IOException("Duplex requires native output");
        canvas.transform(1, 0, 0, -1, 0, height);
        for (var d : model.drawings()) {
            if (d.raster() != null
                    || d.shading() != null
                    || d.threshold() != null
                    || d.ink() != null && d.ink().requiresNativeOutput())
                throw new IOException(
                        "Use native PostScript output for images, shadings and print-specific"
                            + " inks");
            canvas.save();
            for (var clip = d.clip(); clip != null; clip = clip.parent())
                canvas.clip(shape(clip.path(), Matrix.identity()), clip.evenOdd());
            var c = d.color();
            int rgb =
                    0xff000000
                            | channel(c.red()) << 16
                            | channel(c.green()) << 8
                            | channel(c.blue());
            if (d.paint() == GraphicsModel.Paint.STROKE) {
                var m = d.strokeMatrix();
                canvas.transform(m.a(), m.b(), m.c(), m.d(), m.e(), m.f());
                canvas.path(
                        shape(d.path(), m.inverse()),
                        false,
                        null,
                        rgb,
                        new Stroke(
                                d.lineWidth(),
                                d.lineCap(),
                                d.lineJoin(),
                                d.miterLimit(),
                                d.dash(),
                                d.dashOffset()));
            } else
                canvas.path(
                        shape(d.path(), Matrix.identity()),
                        d.paint() == GraphicsModel.Paint.EVEN_ODD_FILL,
                        rgb,
                        null,
                        null);
            canvas.restore();
        }
    }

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
            for (var page : pages) doc.accept(new PostScriptPage(page, 180, 120));
            doc.finish();
        }
    }
}
