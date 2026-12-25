package io.github.carstenartur.afp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InteroperabilityRegressionTest {
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s.replace(" ","")); }
    private static byte[] name(String s) { return s.getBytes(Charset.forName("IBM037")); }
    private static void field(ByteArrayOutputStream out,int id,byte[] body) throws IOException {
        new StructuredField(id,0,0,body).write(out);
    }
    private static void field(ByteArrayOutputStream out,int id,String body) throws IOException {
        field(out,id,hex(body));
    }

    @Test void drawsSignedFractionalRulesWithoutMovingCursor() throws IOException {
        var interpreter=new PtocaTextInterpreter(Charset.forName("IBM037"),"Serif",10,.5,2);
        PtocaReader.read(hex("2bd3 04c7 0014 04d3 000a 07e5 fff6 0001 80 07e6 0003 0002 00"),interpreter);
        assertEquals(new PageModel.Line(10,21.5,5,21.5,3,0xff000000),interpreter.resolvedMarks().get(0));
        assertEquals(new PageModel.Line(10.5,20,10.5,26,1,0xff000000),interpreter.resolvedMarks().get(1));
        assertThrows(IOException.class,()->PtocaReader.read(hex("2bd3 04e4 0002"),interpreter));
    }

    @Test void rejectsCrossedOrMisplacedObjectEnvelopes() throws IOException {
        for(int[] ids:new int[][] {
                {0xd3a8a8,0xd3a8af,0xd3a89b,0xd3a8fb,0xd3a99b,0xd3a9fb,0xd3a9af,0xd3a9a8},
                {0xd3a8c6,0xd3a8ce,0xd3a8fb,0xd3a9fb,0xd3a9c6},
                {0xd3a8a8,0xd3a8af,0xd3eefb,0xd3a9af,0xd3a9a8},
                {0xd3a8a8,0xd3a8af,0xd3a8c9,0xd3a9c9,0xd3a8c9,0xd3a9c9,0xd3a9af,0xd3a9a8},
                {0xd3a8a8,0xd3a8af,0xd3a8c9,0xd3a89b,0xd3a99b,0xd3a9c9,0xd3a9af,0xd3a9a8}
        }) {
            var out=new ByteArrayOutputStream();
            for(int id:ids) field(out,id,new byte[0]);
            assertThrows(IOException.class,()->new AfpParser().parse(new ByteArrayInputStream(out.toByteArray()),new AfpListener() {}));
        }
    }

    @Test void acceptsGrayAndRgbSamplesAndRejectsTruncation() throws IOException {
        for(boolean rgb:new boolean[]{false,true}) {
            var reader=new IocaImageReader(16,true);
            String ide=rgb?"960118 9b080001000000080808":"960108 9b06001200000008";
            String samples=rgb?"fe920006 ff0000 00ff00":"fe920002 36ec";
            IocaParameterReader.read(hex("7000 9101ff 94090002d002d000020001 95020301 "+ide+" "+samples+" 9300 7100"),reader);
            assertArrayEquals(rgb?new int[]{0xffff0000,0xff00ff00}:new int[]{0xff363636,0xffececec},reader.finish(0,0).argb());
        }
        var truncated=new IocaImageReader(16,true);
        IocaParameterReader.read(hex("7000 9101ff 94090002d002d000020001 95020301 960108 fe92000136 9300 7100"),truncated);
        assertThrows(IOException.class,()->truncated.finish(0,0));
    }

    @Test void reassemblesEveryPossibleIocaPartition() throws IOException {
        byte[] bytes=hex("7000 9101ff fe920006 010203040506 9300 7100");
        var expected=new ArrayList<String>();
        IocaParameterReader.read(bytes,(id,data)->expected.add(id+":"+HexFormat.of().formatHex(data)));
        for(int split=0;split<=bytes.length;split++) {
            var actual=new ArrayList<String>();
            var stream=new IocaParameterReader.Stream((id,data)->actual.add(id+":"+HexFormat.of().formatHex(data)));
            stream.accept(java.util.Arrays.copyOf(bytes,split));
            stream.accept(java.util.Arrays.copyOfRange(bytes,split,bytes.length));
            stream.finish();
            assertEquals(expected,actual);
        }
        var incomplete=new IocaParameterReader.Stream((id,data)->fail("Incomplete parameter dispatched"));
        incomplete.accept(hex("fe92000401"));
        assertThrows(IOException.class,incomplete::finish);
    }

    private static byte[] inlineResource(String includeName) throws IOException {
        var out=new ByteArrayOutputStream();
        field(out,0xd3a8c6,name("RG000001"));
        field(out,0xd3a8ce,"d9c5e2f0f0f0f0f1 0000 0a210600000000000000");
        field(out,0xd3a8fb,name("IMG00001"));
        field(out,0xd3a8c7,new byte[0]);
        field(out,0xd3a66b,"034301 084b000002d002d0 094c02000002000001");
        field(out,0xd3ac6b,"0117 000000 000000 00002d00 00 000000 000000 00002d00 00");
        field(out,0xd3abfb,"0005030460");
        field(out,0xd3a6fb,"0002d002d000020001f702010b");
        field(out,0xd3a9c7,new byte[0]);
        field(out,0xd3eefb,"7000 9101ff 94090002d002d000020001 95020301 960108 9b06001200000008 fe92000236ec 9300 7100");
        field(out,0xd3a9fb,name("IMG00001"));
        field(out,0xd3a9ce,name("RES00001"));
        field(out,0xd3a9c6,name("RG000001"));
        var input=new ByteArrayInputStream(AfpFixtures.textPage(List.of(new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        StructuredField f;
        while((f=StructuredField.read(input))!=null) {
            if(f.identifier()==0xd3a9af) {
                for(int offset:new int[]{10,20}) {
                    var iob=new ByteArrayOutputStream();
                    iob.write(name(includeName));
                    iob.write(hex("00fb0000"+HexFormat.of().toHexDigits((byte)offset)+"00001400002d00ffffffffffff01 094c02000004000002 084b000002d002d0 030420"));
                    field(out,0xd3afc3,iob.toByteArray());
                }
            }
            f.write(out);
        }
        return out.toByteArray();
    }

    @Test void resolvesImageTwiceAndRejectsUnknownResources() throws IOException {
        var font=new FontResource("Serif",Charset.forName("IBM037"),12,Map.of());
        var pages=new ArrayList<PageModel>();
        new AfpPageReader(font).read(new ByteArrayInputStream(inlineResource("RES00001")),pages::add);
        var first=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(1));
        var second=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(2));
        assertEquals(4,first.width());
        assertEquals(2,first.height());
        assertTrue(second.x()>first.x());
        assertArrayEquals(new int[]{0xff363636,0xffececec},first.argb());
        assertArrayEquals(first.argb(),second.argb());
        assertThrows(IOException.class,()->new AfpPageReader(font).read(new ByteArrayInputStream(inlineResource("MISSING1")),page->fail("Unexpected page")));
        var bounded=new AfpPageReader(font,Map.of(),Map.of(),new io.github.carstenartur.afp.model.DocumentLimits(5,100));
        assertThrows(IOException.class,()->bounded.read(new ByteArrayInputStream(inlineResource("RES00001")),page->fail("Unexpected page")));
    }
}
