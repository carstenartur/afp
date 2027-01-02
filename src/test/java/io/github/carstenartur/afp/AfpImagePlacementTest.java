package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpImagePlacementTest {
    private static void field(OutputStream out,int id,byte[] body) throws IOException {
        new StructuredField(id,0,0,body).write(out);
    }
    private static void image(OutputStream out,boolean positioned) throws IOException {
        field(out,0xd3a8fb,new byte[0]);
        if(positioned) {
            field(out,0xd3a8c7,new byte[0]);
            field(out,0xd3a6c3,new byte[]{8,0x4b,0,0,2,(byte)208,2,(byte)208,9,0x4c,2,0,0,80,0,0,40});
            byte[] position=new byte[24];
            position[0]=1; position[1]=23; position[4]=10; position[7]=20;
            field(out,0xd3acc3,position);
            field(out,0xd3a9c7,new byte[0]);
        }
        field(out,0xd3eefb,new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,(byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                (byte)0x95,2,3,1,(byte)0xfe,(byte)0x92,0,2,(byte)0x80,1,(byte)0x93,0,0x71,0});
        field(out,0xd3a9fb,new byte[0]);
    }
    private static byte[] fixture() throws IOException {
        var input=new ByteArrayInputStream(AfpFixtures.textPage(List.of(new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        var out=new ByteArrayOutputStream();
        StructuredField f;
        while((f=StructuredField.read(input))!=null) {
            if(f.identifier()==0xd3a9af) { image(out,true); image(out,false); }
            f.write(out);
        }
        return out.toByteArray();
    }
    @Test void placementDoesNotLeakIntoNextImage() throws IOException {
        var pages=new ArrayList<PageModel>();
        new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(fixture()),pages::add);
        var first=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(1));
        var second=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(2));
        assertEquals(10.0,first.x()); assertEquals(20.0,first.y());
        assertEquals(80.0,first.width()); assertEquals(40.0,first.height());
        assertEquals(0.0,second.x()); assertEquals(0.0,second.y());
        assertEquals(8.0,second.width()); assertEquals(2.0,second.height());
        assertArrayEquals(first.argb(),second.argb());
    }
    @Test void cumulativeBudgetRejectsSecondImageAndResetsBetweenReads() throws IOException {
        var font=new FontResource("Serif",Charset.forName("IBM037"),12,Map.of());
        var limited=new AfpPageReader(font,Map.of(),Map.of(),new io.github.carstenartur.afp.model.DocumentLimits(31,100));
        assertThrows(IOException.class,()->limited.read(new ByteArrayInputStream(fixture()),page->fail("Unexpected page")));
        var exact=new AfpPageReader(font,Map.of(),Map.of(),new io.github.carstenartur.afp.model.DocumentLimits(32,4));
        for(int i=0;i<2;i++) {
            var pages=new ArrayList<PageModel>();
            exact.read(new ByteArrayInputStream(fixture()),pages::add);
            assertEquals(1,pages.size());
        }
    }
    @Test void rendersPositionedImagePixels() throws IOException {
        var raster=new java.awt.image.BufferedImage(612,792,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics=raster.createGraphics();
        try {
            new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                    .read(new ByteArrayInputStream(fixture()),new io.github.carstenartur.afp.render.Java2DRenderer(graphics));
        } finally { graphics.dispose(); }
        assertEquals(0xff000000,raster.getRGB(15,25));
        assertEquals(0xffffffff,raster.getRGB(35,25));
        assertEquals(0xff000000,raster.getRGB(85,55));
        assertEquals(0,raster.getRGB(100,100));
    }
    @Test void rendersImageGeometryInSvg() throws Exception {
        var svg=new StringWriter();
        new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(fixture()),new io.github.carstenartur.afp.render.SvgRenderer(svg));
        var factory=javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var doc=factory.newDocumentBuilder().parse(new org.xml.sax.InputSource(new StringReader(svg.toString())));
        var images=doc.getElementsByTagNameNS("http://www.w3.org/2000/svg","image");
        assertEquals(2,images.getLength());
        var first=(org.w3c.dom.Element)images.item(0);
        assertEquals(10.0,Double.parseDouble(first.getAttribute("x")));
        assertEquals(20.0,Double.parseDouble(first.getAttribute("y")));
        assertEquals(80.0,Double.parseDouble(first.getAttribute("width")));
        assertEquals(40.0,Double.parseDouble(first.getAttribute("height")));
    }

    @Test void objectOriginUsesPageResolutionAndExtentUsesObjectResolution() throws IOException {
        var input=new ByteArrayInputStream(fixture());
        var out=new ByteArrayOutputStream();
        for (StructuredField f; (f=StructuredField.read(input))!=null;) {
            var body=f.payload();
            switch (f.identifier()) {
                case 0xd3a6af -> {
                    java.nio.ByteBuffer.wrap(body).putShort(2,(short)7200).putShort(4,(short)3600);
                    field(out,f.identifier(),body);
                }
                case 0xd3a6c3 -> field(out,0xd3a66b,body);
                case 0xd3acc3 -> {
                    body[10]=body[21]=0x2d;
                    body[23]=1;
                    field(out,0xd3ac6b,body);
                }
                default -> f.write(out);
            }
        }
        var pages=new ArrayList<PageModel>();
        new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(out.toByteArray()),pages::add);
        var image=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(1));
        assertEquals(1.0,image.x());
        assertEquals(4.0,image.y());
        assertEquals(80.0,image.width());
        assertEquals(40.0,image.height());
    }
}
