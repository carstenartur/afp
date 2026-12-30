// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpMetadata;
import io.github.carstenartur.afp.AfpMetadataExport;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpScanner;
import io.github.carstenartur.afp.NopDecoder;
import io.github.carstenartur.afp.NopProfile;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.RasterImages;
import java.io.BufferedWriter;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Private, line-oriented bridge to afp_docling.py. Coordinates are top-left points. */
public final class AfpDocling {
    private final BufferedWriter out = new BufferedWriter(
            new OutputStreamWriter(System.out, StandardCharsets.US_ASCII));
    private final boolean embed = Boolean.getBoolean("afp.docling.embedImages");
    private int metadataCount;
    private int metadataBudget = 4 * 1024 * 1024;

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
        if (bridge.embed) ImageIO.setUseCache(false);
        try (var channel = Files.newByteChannel(Path.of(args[0]))) {
            if (Boolean.getBoolean("afp.docling.metadata")) {
                bridge.metadata(channel, Charset.forName(args[1]));
                channel.position(0);
            }
            new AfpPageReader(fallback, Map.of(), named).read(Channels.newInputStream(channel), bridge::page);
        }
        bridge.out.flush();
        if (System.out.checkError()) throw new IOException("Broken output stream");
    }

    private void metadata(SeekableByteChannel channel, Charset charset) throws IOException {
        List<NopDecoder> profiles = List.of();
        String path = System.getProperty("afp.docling.nopProfile");
        if (path != null) {
            try (var input = Files.newInputStream(Path.of(path))) {
                profiles = List.of(NopProfile.load(input).decoder());
            }
        }
        // Keep private fields out of display text and diagnostics. Pass the same
        // ordered JSON objects as the standalone exporter over the ASCII pipe.
        AfpMetadata.read(Channels.newInputStream(channel), AfpScanner.Mode.COMPATIBLE, charset, profiles, item -> {
            if (item.name() == null) return;
            byte[] json = AfpMetadataExport.json(item).getBytes(StandardCharsets.UTF_8);
            if (++metadataCount > 10_000 || (metadataBudget -= json.length) < 0)
                throw new IOException("Docling metadata limit exceeded");
            out.write("M " + Base64.getEncoder().encodeToString(json) + "\n");
        }, diagnostic -> {});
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
                boolean upright = placement.b() == 0 && placement.c() == 0
                        && placement.a() > 0 && placement.d() > 0;
                out.write((upright ? "T " : "R ") + box + " " + payload + "\n");
            } else if (mark instanceof PageModel.Image image) {
                out.write("I " + bounds(placement, image.x(), image.y(), image.width(), image.height()));
                if (embed) writePixels(placement, image.width(), image.pixelWidth(), image);
                out.newLine();
            } else if (mark instanceof PageModel.Jpeg jpeg) {
                out.write("I " + bounds(placement, 0, 0, jpeg.width(), jpeg.height()));
                if (embed) writePixels(placement, jpeg.width(), jpeg.width(), jpeg);
                out.newLine();
            }
        }
    }

    private void writePixels(Transform t, double points, int pixels, PageModel.Mark mark) throws IOException {
        double extent = points * Math.hypot(t.a(), t.b());
        long dpi = extent > 0 ? Math.max(1, Math.round(72.0 * pixels / extent)) : 72;
        out.write(" " + dpi + " ");
        out.flush();
        // Finalize Base64 padding per record, keeping the pipe open for later marks.
        var pipe = new FilterOutputStream(System.out) {
            @Override public void close() throws IOException { flush(); }
            @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
        };
        try (var encoded = Base64.getEncoder().wrap(pipe)) {
            if (mark instanceof PageModel.Jpeg jpeg) {
                encoded.write(jpeg.bytes());
            } else if (!ImageIO.write(RasterImages.toBufferedImage((PageModel.Image) mark), "png", encoded)) {
                throw new IOException("PNG writer unavailable");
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
