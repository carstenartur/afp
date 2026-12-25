package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.render.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

class EmbeddedSfntTest {
    @Test void readsFopTrueTypeAndCff() throws IOException {
        var dir=System.getProperty("afp.sfnt");
        org.junit.jupiter.api.Assumptions.assumeTrue(dir!=null);
        for (String file:List.of("tt.afp","ot.afp")) {
            byte[] data=Files.readAllBytes(Path.of(dir,file));
            var pages=new ArrayList<PageModel>();
            new AfpPageReader().read(new ByteArrayInputStream(data),pages::add);
            assertEquals(1,pages.size());
            var page=pages.getFirst();
            assertEquals(3,page.marks().size());
            double previous=-1;
            for (var mark:page.marks()) {
                var positioned=assertInstanceOf(PageModel.Positioned.class,mark);
                assertInstanceOf(PageModel.Path.class,positioned.mark());
                double x=positioned.state().transform().e();
                assertTrue(x>previous);
                previous=x;
            }
            var rotated=page.rotated(33.5,0,8);
            var svg=new StringWriter();
            new SvgRenderer(svg).render(rotated);
            assertEquals(3,svg.toString().split("<path",-1).length-1);
            assertFalse(svg.toString().contains("<text"));
            var image=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            try { new Java2DRenderer(g).render(rotated); } finally { g.dispose(); }
            assertTrue(Arrays.stream(image.getRGB(0,0,64,64,null,0,64)).anyMatch(pixel->pixel!=0));
            assertThrows(IOException.class,()->new AfpPageReader(new DocumentLimits(100,100))
                    .read(new ByteArrayInputStream(data),p->fail()));
            var out=new ByteArrayOutputStream();
            var in=new ByteArrayInputStream(data);
            StructuredField f;
            while ((f=StructuredField.read(in))!=null) {
                if (f.identifier()==0xd3ee9b)
                    f=new StructuredField(f.identifier(),0,0,HexFormat.of().parseHex("2bd304d3002204c7000003f10103da41"));
                f.write(out);
            }
            assertThrows(java.nio.charset.CharacterCodingException.class,()->new AfpPageReader()
                    .read(new ByteArrayInputStream(out.toByteArray()),p->fail()));
        }
    }
}
