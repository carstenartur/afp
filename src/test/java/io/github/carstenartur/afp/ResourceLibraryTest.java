package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.render.PageModel;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ResourceLibraryTest {
    private static final String NAME="e2f1c3d6c4c5d8d9";
    private static final String LINE="210400000000810400640064";

    private static byte[] stream(String... fields) throws IOException {
        var out=new ByteArrayOutputStream();
        for (String field : fields) {
            var body=HexFormat.of().parseHex(field.substring(6));
            new StructuredField(Integer.parseInt(field.substring(0,6),16),0,0,body).write(out);
        }
        return out.toByteArray();
    }

    private static byte[] graphic(String orders,int system) throws IOException {
        return graphic(orders,system,"");
    }

    private static byte[] graphic(String orders,int system,String prefix) throws IOException {
        String data="700cf0f0f0f10000"+"%04x".formatted(orders.length()/2)+"00000000"+orders;
        return stream("d3a8bb","d3a8c7","d3a66b034301084b000009600960094c02000064000064",
                "d3ac6b011700000000000000002d000000000000000000002d000"+system,
                "d3a6bb"+prefix+"f612400000000960096000000000006400000064","d3a9c7",
                "d3eebb"+data.substring(0,32),"d3eebb"+data.substring(32),"d3a9bb");
    }

    private static byte[] segment(String orders) throws IOException {
        var out=new ByteArrayOutputStream();
        out.write(stream("d3a85f"+NAME));
        out.write(graphic(orders,0));
        out.write(graphic(LINE,1));
        out.write(stream("d3a95f"+NAME));
        return out.toByteArray();
    }

    private static byte[] document(boolean mapped) throws IOException {
        var out=new ByteArrayOutputStream();
        out.write(stream("d3a8a8","d3a8af","d3a8c9"));
        if (mapped) out.write(stream("d3b15f0c00000000000000"+NAME));
        out.write(stream("d3a6af000009600960000700000900000000","d3a9c9",
                "d3af5f"+NAME+"0000780000f0","d3a9af","d3a9a8"));
        return out.toByteArray();
    }

    private static PageModel render(byte[] data,AfpResourceLibrary library,boolean browser) throws IOException {
        var result=new ArrayList<PageModel>();
        var input=new ByteArrayInputStream(data);
        if (!browser) new AfpPageReader().read(input,result::add,library);
        else {
            var index=PreviewIndex.read(input,new PreviewIndex.Fonts() {
                public void register(String alias,byte[] font) { fail("Unexpected font"); }
                public double measure(String alias,double size,String text) { return fail("Unexpected text"); }
            },null,library);
            var range=index.page(0);
            assertEquals(9,range.start());
            new PreviewReader(" ".repeat(256),10,6).read(
                    new ByteArrayInputStream(data,range.start(),range.length()),result::add,index);
        }
        assertEquals(1,result.size());
        return result.getFirst();
    }

    @Test void externalSegmentsInheritUnitsAndRespectEachObjectOrigin() throws IOException {
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment(LINE)));
        for (boolean mapped : List.of(true,false)) {
            var data=document(mapped);
            var page=render(data,library,false);
            assertEquals(page,render(data,library,true));
            assertEquals(2,page.marks().size());
            var first=assertInstanceOf(PageModel.Positioned.class,page.marks().getFirst());
            var second=assertInstanceOf(PageModel.Positioned.class,page.marks().getLast());
            assertEquals(36,first.state().transform().e());
            assertEquals(72,first.state().clips().getFirst().transform().f());
            assertEquals(0,second.state().transform().e());
            assertEquals(first.mark(),second.mark());
            var path=assertInstanceOf(PageModel.Path.class,first.mark());
            assertEquals(List.of(new PageModel.Move(0,30),new PageModel.To(30,0)),path.segments());
        }
    }

    @Test void inlineAndStandaloneWrappersMatch() throws IOException {
        var wrapped=new ByteArrayOutputStream();
        wrapped.write(stream("d3a8ce"+NAME+"00000a21fb00000000000000"));
        wrapped.write(segment(LINE));
        wrapped.write(stream("d3a9ce"+NAME));
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(wrapped.toByteArray()));
        var all=new ByteArrayOutputStream();
        all.write(stream("d3a8c6"+NAME));
        all.write(wrapped.toByteArray());
        all.write(stream("d3a9c6"+NAME));
        all.write(document(true));
        assertEquals(render(document(true),library,true),render(all.toByteArray(),AfpResourceLibrary.EMPTY,false));
    }

    @Test void filledBoxReachesRasterAndSvgWithCorrectOrigin() throws IOException {
        String rgb="b20d000100000000080808002255cc";
        String box="6880c00a2000000a000a005a005a6000";
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment(rgb+box)));
        var page=render(document(false),library,false);
        assertEquals(page,render(document(false),library,true));
        var raster=new java.awt.image.BufferedImage(100,120,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var target=raster.createGraphics();
        try { new io.github.carstenartur.afp.render.Java2DRenderer(target).render(page); }
        finally { target.dispose(); }
        assertEquals(0xff2255cc,raster.getRGB(51,87));
        assertEquals(0,raster.getRGB(37,73));
        var svg=new StringWriter();
        new io.github.carstenartur.afp.render.SvgRenderer(svg).render(page);
        assertTrue(svg.toString().contains("fill-rule=\"evenodd\" fill=\"#2255cc\""));
    }

    @Test void rejectsDocumentsAsResourcesAndBadDrawingOrders() throws IOException {
        assertThrows(IOException.class,()->AfpResourceLibrary.read(new ByteArrayInputStream(document(false))));
        assertThrows(IOException.class,()->AfpResourceLibrary.read(new InputStream[65]));
        for (boolean browser : List.of(true,false)) {
            assertThrows(IOException.class,()->render(document(false),AfpResourceLibrary.EMPTY,browser));
            var duplicate=AfpResourceLibrary.read(new ByteArrayInputStream(segment(LINE)),new ByteArrayInputStream(segment(LINE)));
            assertThrows(IOException.class,()->render(document(true),duplicate,browser));
            for (String invalid : List.of("810400","ff00","68a0"+LINE,"a50c00010002","2103000000")) {
                var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment(invalid)));
                assertThrows(IOException.class,()->render(document(true),library,browser),invalid);
            }
        }
    }

    @Test void contiguousLinesKeepDashPhaseAndSignedDeltas() throws IOException {
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment("1a021b0118021902"+LINE+"a102ff02")));
        var page=render(document(false),library,false);
        assertEquals(page,render(document(false),library,true));
        assertEquals(2,page.marks().size());
        var path=(PageModel.Path)((PageModel.Positioned)page.marks().getFirst()).mark();
        assertEquals(new PageModel.To(29.7,-.6),path.segments().getLast());
        assertEquals(PageModel.Cap.SQUARE,path.stroke().cap());
        assertEquals(PageModel.Join.BEVEL,path.stroke().join());
        assertEquals(1.8,path.stroke().dash().getFirst(),1e-10);
    }

    @Test void explicitWidthOverridesProfileOnlyWithinObject() throws IOException {
        var out=new ByteArrayOutputStream();
        out.write(stream("d3a85f"+NAME));
        out.write(graphic("1902"+LINE,0,"21061180008f000a"));
        out.write(graphic("1808"+LINE+"1807a102ff02",1));
        out.write(stream("d3a95f"+NAME));
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(out.toByteArray()));
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(document(false)),pages::add,library,.4);
        var marks=pages.getFirst().marks();
        assertEquals(2,marks.size());
        var first=(PageModel.Path)((PageModel.Positioned)marks.getFirst()).mark();
        var last=(PageModel.Path)((PageModel.Positioned)marks.getLast()).mark();
        assertEquals(1,first.strokeWidth());
        assertEquals(.4,last.strokeWidth());
        assertEquals(new PageModel.Move(30,0),last.segments().getFirst());
    }

    @Test void customDashesScaleWithWidthAndReachJava2D() throws IOException {
        var orders="200401800200190a1a01210400000032810400640032";
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment(orders)));
        var page=render(document(false),library,false);
        assertEquals(page,render(document(false),library,true));
        var path=(PageModel.Path)((PageModel.Positioned)page.marks().getFirst()).mark();
        assertEquals(List.of(4.5,6.0),path.stroke().dash());
        var image=new java.awt.image.BufferedImage(100,120,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics=image.createGraphics();
        try {
            new io.github.carstenartur.afp.render.Java2DRenderer(graphics).render(page);
        } finally {
            graphics.dispose();
        }
        assertEquals(0xff000000,image.getRGB(38,87));
        assertEquals(0,image.getRGB(43,87));
        assertEquals(0xff000000,image.getRGB(48,87));
    }

    @Test void rejectInvalidLineOrdersAndProfiles() throws IOException {
        for (double width : new double[]{Double.NaN,-1,.01,3277,Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class,()->GocaReader.checkWidth(width));
        for (String invalid : List.of("20020000","1809","1a04","1b04","a10100","85020000")) {
            var library=AfpResourceLibrary.read(new ByteArrayInputStream(segment(LINE+invalid)));
            for (boolean web : List.of(false,true))
                assertThrows(IOException.class,()->render(document(false),library,web));
        }
    }
}
