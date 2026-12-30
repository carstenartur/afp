// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.raster.RasterPage;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlRendererTest {
    static byte[] image(String type) throws IOException {
        var image=new BufferedImage(12,12,BufferedImage.TYPE_INT_RGB);
        for (int i=0;i<144;i++) image.setRGB(i%12,i/12,0xff0000);
        var out=new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image,type,out));
        return out.toByteArray();
    }
    static int[] render(String xml,byte[] image) throws IOException {
        var job=PpmlJob.read(new ByteArrayInputStream(xml.getBytes(UTF_8)),Map.of("logo.jpg",image));
        int[][] pixel=new int[1][];
        DocumentJob.run(job.source(),p -> pixel[0]=RasterPage.render(p,120,90),DocumentJob.Limits.DEFAULT);
        return pixel[0];
    }
    @Test void originReuseAndTransforms() throws IOException {
        for (String type:List.of("jpeg","png","tiff")) {
            var xml=PpmlResourcesTest.REUSED.replace("image/jpeg","image/"+type);
            var pixels=render(xml,image(type));
            assertEquals(200,Arrays.stream(pixels).filter(argb->argb!=-1).count());
            assertEquals(ImageIO.read(new ByteArrayInputStream(image(type))).getRGB(0,0),pixels[62*120+5]);
            assertEquals(-1,pixels[82*120+5]);
        }
        var shifted=PpmlProfileTest.ONE.replace("0 0 120 90","1 2 121 92").replace("</OBJECT>",
                "<VIEW><TRANSFORM Matrix='2 0 0 1 4 0'/><CLIP_RECT Rectangle='10 0 16 15'/></VIEW></OBJECT>");
        var pixels=render(shifted,image("jpeg"));
        assertEquals(90,Arrays.stream(pixels).filter(argb->argb!=-1).count());
        assertNotEquals(-1,pixels[69*120+14]);
        assertEquals(-1,pixels[69*120+13]);
    }
    @Test void emptyVariableContentAndSubsetDeclarations() throws Exception {
        String header="<CONFORMANCE Subset='Example' Level='A'/><CONFORMANCE Subset='Other'/>";
        String xml=PpmlProfileTest.ONE.replace("<JOB>","").replace("/><DOCUMENT", "/><JOB><DOCUMENT")
                .replace("<PAGE_DESIGN",header+"<PAGE_DESIGN").replace("<OBJECT ","<OBJECT Class='variable' ")
                .replace(PpmlResourcesTest.IMAGE,"<INTERNAL_DATA/>");
        assertTrue(Arrays.stream(render(xml,image("png"))).allMatch(pixel->pixel==-1));
        assertThrows(IOException.class,()->PpmlProfileTest.validate(xml.replace("<INTERNAL_DATA/>","")));
        assertThrows(IOException.class,()->PpmlProfileTest.validate(xml.replace("Subset='Other'","")));
        assertThrows(IOException.class,()->PpmlProfileTest.validate(xml.replace("<JOB>",header+"<JOB>")));
    }

    @Test void rejectUnknownOrUnapprovedSource() throws Exception {
        assertThrows(IOException.class,()->render(PpmlProfileTest.ONE,image("png")));
        assertThrows(IOException.class,()->render(PpmlProfileTest.ONE.replace("image/jpeg",
                "application/postscript"), "showpage".getBytes(UTF_8)));
    }
}
