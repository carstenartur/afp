// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

/** Audit a single standalone image. Geometry does not affect the source sample order. */
public class InspectCmyk implements Page.Canvas {
    private final PageModel.Image original;
    private int checked;

    private InspectCmyk(PageModel.Image original) {
        this.original = original;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("standalone-image.afp");
        PageModel.Image image;
        try (var input = Files.newInputStream(Path.of(args[0]))) {
            image = new AfpPageReader().readImage(input);
        }
        if (!image.hasCmyk()) throw new IOException("Image has no native CMYK samples");
        int ink = image.ink(0);
        System.out.printf("%dx%d first C=%d M=%d Y=%d K=%d alpha=%d%n",
                image.pixelWidth(), image.pixelHeight(), ink >>> 24, (ink >>> 16) & 255,
                (ink >>> 8) & 255, ink & 255, image.alpha(0));

        var page = new DocumentPage(new PageModel(image.width(), image.height(), List.of(image)));
        var audit = new InspectCmyk(image);
        DocumentJob.run(sink -> sink.accept(page), p -> p.replay(audit), DocumentJob.Limits.DEFAULT);
        if (audit.checked == 0) throw new IOException("No process samples delivered");
        System.out.println("Verified process samples = " + audit.checked);
    }

    @Override public void processPixels(Page.ProcessImage image) throws IOException {
        if (image.pixelWidth() != original.pixelWidth() || image.pixelHeight() != original.pixelHeight())
            throw new IOException("Process image dimensions changed");
        int pixels = Math.multiplyExact(image.pixelWidth(), image.pixelHeight());
        for (int i = 0; i < pixels; i++) {
            if (image.ink(i) != original.ink(i) || image.alpha(i) != original.alpha(i))
                throw new IOException("Changed sample at index " + i);
            checked++;
        }
    }

    @Override public void save() {}
    @Override public void restore() {}
    @Override public void transform(double a, double b, double c, double d, double e, double f) {}

    // Reject unexpected drawing operations, including the default conversion to RGB.
    @Override public void pixels(int width, int height, int[] argb) throws IOException {
        throw new IOException("Received a preview instead of native separations");
    }
    @Override public void jpeg(Object key, int w, int h, Supplier<byte[]> bytes) {
        throw new UnsupportedOperationException();
    }
    @Override public void clip(Page.Shape shape, boolean evenOdd) {
        throw new UnsupportedOperationException();
    }
    @Override public void path(Page.Shape shape, boolean evenOdd, Integer fill, Integer ink, Page.Stroke stroke) {
        throw new UnsupportedOperationException();
    }
    @Override public void text(String family, String text, double size, double x, double y, int color) {
        throw new UnsupportedOperationException();
    }
}
