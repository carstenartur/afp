// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.RasterRenderSession;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Compare generated AFP jobs with Poppler rasters of separately generated PDFs. */
public class VisualCheck {
    public static void main(String[] args) throws IOException {
        var root = Path.of(args[0]);
        for (String job : new String[]{"card", "chart", "stretch"}) {
            var reference = ImageIO.read(root.resolve(job+"-1.png").toFile());
            check(reference != null && !Files.exists(root.resolve(job+"-2.png")), job+" PDF page count");
            int[] pages = {0};
            var renderer = new RasterRenderSession(100_000, actual -> {
                check(++pages[0] == 1, job+" extra AFP page");
                compare(job, actual, reference);
            });
            try (var in = Files.newInputStream(root.resolve(job+".afp"))) {
                new AfpPageReader().read(in, renderer);
            }
            check(pages[0] == 1, job+" missing AFP page");
        }
    }

    private static void compare(String job, BufferedImage actual, BufferedImage reference) {
        boolean chart = job.equals("chart");
        boolean stretch = job.equals("stretch");
        int width = chart ? 288 : 216, height = chart ? 216 : 288;
        for (var image : new BufferedImage[]{actual, reference}) {
            check(image.getWidth()==width && image.getHeight()==height, job+" page size");
            if (chart) {
                probe(image, 54, 135, 0x125289);
                probe(image, 105, 80, 0x197354);
                probe(image, 160, 72, 0xd45727);
                probe(image, 165, 126, 0x201844);
                probe(image, 177, 126, 0xffffff);
            } else {
                probe(image, 10, 70, 0x201844);
                probe(image, 50, 45, 0x000000);
                probe(image, 75, 58, 0xff0000);
                probe(image, 150, 58, 0x008000);
                probe(image, 70, 100, 0x0000ff);
                probe(image, 122, 240, 0x0000ff);
                probe(image, 165, 240, 0xffff00);
                probe(image, 72, stretch ? 190 : 159, 0x008000);
            }
        }
        // In the stretch variant FOP writes a scale-to-fit AFP mapping. Check
        // both sets of bounds, then gate agreement outside this one placement.
        if (stretch) {
            bounds(actual, 36, 183, 83, 214);
            bounds(reference, 36, 150, 84, 246);
        }
        var whole = new Metrics();
        var comparable = new Metrics();
        for (int y=0; y<height; y++) {
            for (int x=0; x<width; x++) {
                int a = onWhite(actual.getRGB(x,y));
                int b = onWhite(reference.getRGB(x,y));
                whole.add(a,b);
                if (!stretch || !lowerLeft(x,y)) comparable.add(a,b);
            }
        }
        whole.report(job);
        if (stretch) comparable.report(job+" outside lower left");
        check(comparable.union>15_000 && comparable.overlap()>=0.94 && comparable.error()<=11,
                job+" visual regression");
    }

    private static boolean lowerLeft(int x, int y) {
        return x>=30 && x<100 && y>=145 && y<256;
    }

    private static void bounds(BufferedImage image, int left, int top, int right, int bottom) {
        int x0=image.getWidth(), y0=image.getHeight(), x1=-1, y1=-1;
        for (int y=0; y<image.getHeight(); y++) {
            for (int x=0; x<image.getWidth(); x++) {
                if (!lowerLeft(x,y) || !ink(onWhite(image.getRGB(x,y)))) continue;
                x0=Math.min(x,x0);
                x1=Math.max(x,x1);
                y0=Math.min(y,y0);
                y1=Math.max(y,y1);
            }
        }
        check(Math.abs(x0-left)<=1 && Math.abs(y0-top)<=1
                && Math.abs(x1-right)<=1 && Math.abs(y1-bottom)<=1, "Stretch mapping changed");
    }

    private static void probe(BufferedImage image, int x, int y, int rgb) {
        check(onWhite(image.getRGB(x,y))==rgb, "Unexpected colour at "+x+","+y);
    }

    private static int onWhite(int argb) {
        int alpha = argb>>>24;
        int rgb = 0;
        for (int shift=0; shift<=16; shift+=8) {
            int channel = (argb>>>shift)&255;
            rgb |= (255 - ((255-channel)*alpha+127)/255)<<shift;
        }
        return rgb;
    }

    private static boolean ink(int rgb) {
        return (rgb>>>16)<230 || ((rgb>>>8)&255)<230 || (rgb&255)<230;
    }

    private static final class Metrics {
        int union, intersection;
        long totalError;

        void add(int a, int b) {
            if (!ink(a) && !ink(b)) return;
            union++;
            if (ink(a) && ink(b)) intersection++;
            for (int shift=0; shift<=16; shift+=8)
                totalError += Math.abs(((a>>>shift)&255)-((b>>>shift)&255));
        }

        double overlap() { return (double) intersection/union; }
        double error() { return totalError/(3.0*union); }

        void report(String label) {
            System.out.printf(Locale.ROOT, "%s ink union=%d IoU=%.6f RGB MAE=%.4f%n",
                    label, union, overlap(), error());
        }
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }
}
