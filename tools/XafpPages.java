import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.Java2DRenderer;
import io.github.carstenartur.afp.render.PageModel;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Offline check for the three pinned xAFP originals. Render each page at 96 dpi. */
class XafpPages {
    public static void main(String[] args) throws Exception {
        if (!args[1].equals("--measure")) {
            render(args[0],Path.of(args[1]));
            return;
        }
        var stats=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        for (int i=0;i<4;i++) {
            long bytes=stats.getCurrentThreadAllocatedBytes();
            long start=System.nanoTime();
            int pages=render(args[0],null);
            long nanos=System.nanoTime()-start;
            long allocated=stats.getCurrentThreadAllocatedBytes()-bytes;
            System.out.printf(java.util.Locale.ROOT,"%s %d %d %.3f s %.2f MiB allocated%n",
                    Path.of(args[0]).getFileName(),i,pages,nanos/1e9,allocated/1048576.0);
        }
    }

    private static int render(String file,Path output) throws Exception {
        var reader=new AfpPageReader(new DocumentLimits(100_000_000,64_000_000,8_000_000));
        var photos=new Java2DRenderer.PhotoCache();
        int[] number={0};
        try (var stream=Files.newInputStream(Path.of(file))) {
            reader.read(stream,page->{
                int images=0;
                for (var mark:page.marks()) {
                    while (mark instanceof PageModel.Positioned p) mark=p.mark();
                    if (mark instanceof PageModel.Image || mark instanceof PageModel.Jpeg) images++;
                }
                double scale=96.0/72;
                int width=(int)Math.round(page.width()*scale),height=(int)Math.round(page.height()*scale);
                var pixels=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
                var g=pixels.createGraphics();
                try {
                    g.setColor(Color.WHITE);
                    g.fillRect(0,0,width,height);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    var renderer=new Java2DRenderer(g,photos);
                    if (output==null) {
                        // Same fixed device scale as the pre-optimization workload.
                        g.scale(scale,scale);
                        renderer.render(page);
                    } else renderer.renderFitted(page,width,height);
                } finally { g.dispose(); }
                number[0]++;
                if (output==null) return;
                if (number[0]<=15) ImageIO.write(pixels,"png",output.resolve(number[0]+".png").toFile());
                System.out.println(width+" "+height+" "+page.marks().size()+" "+images);
            },io.github.carstenartur.afp.AfpResourceLibrary.EMPTY,0.4);
        }
        return number[0];
    }
}
