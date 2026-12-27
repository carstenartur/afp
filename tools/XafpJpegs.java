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

/** Isolate JPEG placement and sampling at the 240 dpi of the pinned xAFP baselines. */
class XafpJpegs {
    public static void main(String[] args) throws Exception {
        var reader=new AfpPageReader(new DocumentLimits(100_000_000,64_000_000,8_000_000));
        var photos=new Java2DRenderer.PhotoCache();
        int[] number={0};
        try (var stream=Files.newInputStream(Path.of(args[0]))) {
            reader.read(stream,page->{
                int n=++number[0];
                if (n>15 || page.marks().isEmpty() || !page.marks().stream().allMatch(
                        m->m instanceof PageModel.Positioned p && p.mark() instanceof PageModel.Jpeg)) return;
                int w=(int)Math.round(page.width()*240/72),h=(int)Math.round(page.height()*240/72);
                System.out.println(n+" "+w+" "+h+" "+page.marks().size());
                for (boolean rounded:new boolean[]{false,true}) {
                    var pixels=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                    var g=pixels.createGraphics();
                    try {
                        g.setColor(Color.WHITE);
                        g.fillRect(0,0,w,h);
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                        new Java2DRenderer(g,photos).renderFitted(rounded?page.withWholePointJpegs():page,w,h);
                    } finally { g.dispose(); }
                    ImageIO.write(pixels,"png",Path.of(args[1],n+"-"+rounded+".png").toFile());
                }
            });
        }
    }
}
