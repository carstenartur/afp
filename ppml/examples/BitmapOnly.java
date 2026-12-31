// SPDX-License-Identifier: MIT
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.raster.RasterPage;
import io.github.carstenartur.ppml.PpmlDecoders;
import io.github.carstenartur.ppml.PpmlJob;
import io.github.carstenartur.ppml.PpmlRenderer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import javax.imageio.ImageIO;

/** Run with PPML, Document Core and its renderer, without AFP, PDFBox or JavaPostScript. */
public final class BitmapOnly {
    public static void main(String[] args) throws IOException {
        String xml="""
                <PPML xmlns="urn://www.podi.org/ppml/ppml3" Version="3.0">
                  <JOB><PAGE_DESIGN TrimBox="0 0 16 16"/>
                    <DOCUMENT><PAGE><MARK Position="0 0"><OBJECT Position="0 0">
                      <SOURCE Format="image/png" Dimensions="16 16">
                        <EXTERNAL_DATA Src="logo.png"/>
                      </SOURCE>
                    </OBJECT></MARK></PAGE></DOCUMENT>
                  </JOB>
                </PPML>
                """;
        var image=new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,0xff00ff00);
        var png=new ByteArrayOutputStream();
        if (!ImageIO.write(image,"PNG",png)) throw new IOException("Missing PNG writer");
        var job=PpmlJob.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
                Map.of("logo.png",png.toByteArray()));
        var source=job.source(new PpmlRenderer(144,null),PpmlDecoders.NONE);
        var usage=DocumentJob.run(source,page->{
            if (RasterPage.render(page,16,16)[128]!=0xff00ff00) throw new AssertionError("Wrong pixel");
        },DocumentJob.Limits.DEFAULT);
        if (usage.pages()!=1) throw new AssertionError("Missing page");
        System.out.println("Bitmap-only PPML rendering passed");
    }
}
