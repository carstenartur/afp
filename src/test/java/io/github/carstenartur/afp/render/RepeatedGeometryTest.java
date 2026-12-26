package io.github.carstenartur.afp.render;

import io.github.carstenartur.afp.model.Transform;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RepeatedGeometryTest {
    private static PageModel.Path box(int ink) {
        return new PageModel.Path(List.of(new PageModel.Move(0,0),new PageModel.To(2,0),
                new PageModel.To(2,2),new PageModel.To(0,2),new PageModel.Close()),ink,null,1);
    }

    @Test void sharesOnlyIdenticalPathsAndPreservesPositionsAndLabels() throws Exception {
        var marks=new ArrayList<PageModel.Mark>();
        var red=box(0xffff0000);
        var blue=box(0xff0000ff);
        for (int i=0;i<64;i++)
            marks.add(PageModel.position(i%2==0?red:blue,new Transform(1,0,0,1,i*3,0)));
        var page=new PageModel(192,2,marks);
        var writer=new StringWriter();
        new SvgWriter(writer,RasterImages::png,p->"A&B").render(page);
        var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(writer.toString())));
        var paths=doc.getElementsByTagName("path");
        var uses=doc.getElementsByTagName("use");
        assertEquals(2,paths.getLength());
        assertEquals(64,uses.getLength());
        for (int i=0;i<64;i++) {
            var attrs=uses.item(i).getAttributes();
            assertEquals("translate("+(i*3.0)+" 0.0)",attrs.getNamedItem("transform").getNodeValue());
            assertEquals("A&B",attrs.getNamedItem("aria-label").getNodeValue());
            assertEquals("#"+paths.item(i%2).getAttributes().getNamedItem("id").getNodeValue(),
                    attrs.getNamedItem("href").getNodeValue());
        }
        var pixels=new BufferedImage(192,2,BufferedImage.TYPE_INT_ARGB);
        var g=pixels.createGraphics();
        try { new Java2DRenderer(g).render(page); } finally { g.dispose(); }
        for (int i=0;i<64;i++) {
            assertEquals(i%2==0?0xffff0000:0xff0000ff,pixels.getRGB(3*i,1));
            assertEquals(0,pixels.getRGB(3*i+2,1));
        }
    }

    @Test void cachedOutlinesRemainStandaloneAcrossPagesWithRotation() throws Exception {
        var cache=new SvgWriter.OutlineCache();
        var red=box(0xffff0000);
        var rotation=new Transform(0,1,-1,0,2,0);
        for (var path:List.of(red,box(0xff0000ff),red)) {
            var marks=java.util.Collections.<PageModel.Mark>nCopies(64,PageModel.position(path,rotation));
            var writer=new StringWriter();
            new SvgWriter(writer,RasterImages::png,p->null,new SvgWriter.JpegCache(),cache)
                    .render(new PageModel(2,2,marks));
            var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new InputSource(new StringReader(writer.toString())));
            var definition=(org.w3c.dom.Element)doc.getElementsByTagName("path").item(0);
            assertEquals(path==red?"#ff0000":"#0000ff",definition.getAttribute("fill"));
            var use=(org.w3c.dom.Element)doc.getElementsByTagName("use").item(63);
            assertEquals("#"+definition.getAttribute("id"),use.getAttribute("href"));
            assertEquals("matrix(0.0 1.0 -1.0 0.0 2.0 0.0)",use.getAttribute("transform"));
        }
    }

    @Test void wholePointJpegsRoundExtentsAndLeaveOtherMarksAlone() {
        var jpeg=new PageModel.Jpeg(100,50,new byte[0]);
        var origin=new Transform(.24,0,0,.255,-1.7,.3);
        var normal=PageModel.position(jpeg,origin);
        var rotated=PageModel.position(jpeg,new Transform(0,.24,-.24,0,.3,.4));
        var small=PageModel.position(jpeg,new Transform(.005,0,0,.24,.3,.4));
        var page=new PageModel(100,100,List.of(normal,rotated,small,box(0xff000000)));
        var rounded=page.withWholePointJpegs();
        var result=(PageModel.Positioned)rounded.marks().getFirst();
        assertSame(jpeg,result.mark());
        assertEquals(new Transform(.24,0,0,.26,-2,0),result.state().transform());
        assertEquals(origin,normal.state().transform());
        for (int i=1;i<4;i++) assertSame(page.marks().get(i),rounded.marks().get(i));
        assertSame(rounded,rounded.withWholePointJpegs());
    }

    @Test void centersFittedViewportAndPreservesCallerTransform() {
        var pixels=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        var g=pixels.createGraphics();
        try {
            g.translate(1,2);
            var before=g.getTransform();
            var renderer=new Java2DRenderer(g);
            var page=new PageModel(4,2,List.of(box(0xffff0000)));
            renderer.renderFitted(page,12,12);
            assertEquals(before,g.getTransform());
            assertEquals(0,pixels.getRGB(1,4));
            assertEquals(0xffff0000,pixels.getRGB(1,5));
            assertEquals(0,pixels.getRGB(7,5));
            assertThrows(IllegalArgumentException.class,()->renderer.renderFitted(page,0,1));
        } finally { g.dispose(); }
    }

    @Test void downsamplingKeepsFineLinesAndRestoresFullDetailOnZoom() throws Exception {
        var source=new BufferedImage(64,64,BufferedImage.TYPE_INT_RGB);
        for (int y=0;y<64;y++) for (int x=0;x<64;x++)
            source.setRGB(x,y,x%8==0?0:0xffffff);
        var data=new java.io.ByteArrayOutputStream();
        assertTrue(javax.imageio.ImageIO.write(source,"jpeg",data));
        var jpeg=new PageModel.Jpeg(64,64,data.toByteArray());
        var page=new PageModel(64,64,List.of(jpeg));
        var cache=new Java2DRenderer.PhotoCache();
        for (int size:new int[]{8,64,8}) {
            var pixels=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
            var g=pixels.createGraphics();
            try {
                new Java2DRenderer(g,cache).renderFitted(page,size,size);
            } finally { g.dispose(); }
            if (size==8) {
                int gray=pixels.getRGB(0,0)&255;
                assertTrue(gray>200 && gray<245);
            } else {
                assertTrue((pixels.getRGB(0,0)&255)<30);
                assertTrue((pixels.getRGB(4,0)&255)>225);
            }
        }
    }
}
