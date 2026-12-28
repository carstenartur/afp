// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** Private, line-oriented bridge to afp_docling.py. Coordinates are top-left points. */
public final class AfpDocling {
    private final BufferedWriter out = new BufferedWriter(
            new OutputStreamWriter(System.out, StandardCharsets.US_ASCII));

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || args.length % 2 != 0)
            throw new IllegalArgumentException("Expected input.afp charset [name charset]...");
        var fallback = new FontResource("Monospaced", Charset.forName(args[1]), 10, Map.of());
        var named = new HashMap<String, FontResource>();
        for (int i = 2; i < args.length; i += 2) {
            var font = new FontResource("Monospaced", Charset.forName(args[i + 1]), 10, Map.of());
            if (args[i].isBlank() || named.putIfAbsent(args[i], font) != null)
                throw new IllegalArgumentException("Empty or duplicate font name");
        }
        var bridge = new AfpDocling();
        try (var input = Files.newInputStream(Path.of(args[0]))) {
            new AfpPageReader(fallback, Map.of(), named).read(input, bridge::page);
        }
        bridge.out.flush();
        if (System.out.checkError()) throw new IOException("Broken output stream");
    }

    private void page(PageModel page) throws IOException {
        out.write("P " + page.width() + " " + page.height() + "\n");
        for (var mark : page.marks()) {
            var placement = Transform.IDENTITY;
            if (mark instanceof PageModel.Positioned positioned) {
                placement = positioned.state().transform();
                mark = positioned.mark();
            }
            if (mark instanceof PageModel.Text text && !text.value().isEmpty()) {
                // Approximate run box. The display list records baselines without glyph metrics.
                int count = text.value().codePointCount(0, text.value().length());
                var box = bounds(placement, text.x(), text.y() - 0.8 * text.size(),
                        0.6 * text.size() * count, text.size());
                var payload = Base64.getEncoder().encodeToString(text.value().getBytes(StandardCharsets.UTF_8));
                out.write("T " + box + " " + payload + "\n");
            } else if (mark instanceof PageModel.Image image) {
                out.write("I " + bounds(placement, image.x(), image.y(), image.width(), image.height()) + "\n");
            } else if (mark instanceof PageModel.Jpeg jpeg) {
                out.write("I " + bounds(placement, 0, 0, jpeg.width(), jpeg.height()) + "\n");
            }
        }
    }

    private static String bounds(Transform t, double x, double y, double width, double height) {
        double left = Double.POSITIVE_INFINITY, top = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (double u : new double[] {x, x + width}) {
            for (double v : new double[] {y, y + height}) {
                var point = t.apply(u, v);
                left = Math.min(left, point.x());
                top = Math.min(top, point.y());
                right = Math.max(right, point.x());
                bottom = Math.max(bottom, point.y());
            }
        }
        return left + " " + top + " " + right + " " + bottom;
    }
}
