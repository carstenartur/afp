package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.*;
import org.junit.jupiter.api.Test;

class FocaRasterFontTest {
    private static byte[] name(String name) { return name.getBytes(Charset.forName("IBM500")); }
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s); }
    private static void write(ByteArrayOutputStream out,int id,byte[]... chunks) throws IOException {
        var b=new ByteArrayOutputStream();
        for (byte[] part:chunks) b.writeBytes(part);
        new StructuredField(id,0,0,b.toByteArray()).write(out);
    }
    private static InputStream codePage(int count) throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a887,name("TESTPAGE"));
        write(out,0xd3a687,ByteBuffer.allocate(42).putShort(32,(short)8).putInt(34,count).array());
        write(out,0xd3a787,name("GLYPH001"),hex("800a004088"));
        write(out,0xd38c87,name("GLYPH001"),hex("4040"),name("GLYPH001"),hex("0041"));
        write(out,0xd38c87,name("GLYPH001"),hex("2042"));
        write(out,0xd3a987,name("TESTPAGE"));
        return new ByteArrayInputStream(out.toByteArray());
    }
    private static InputStream font(int index) throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a889,name("TESTFONT"));
        write(out,0xd3a689,new byte[80]);
        write(out,0xd3a789,hex("01050000000009600960000700031a1c000000041608"));
        write(out,0xd3a289,hex("0007000300000000"));
        write(out,0xd3ae89,ByteBuffer.allocate(26).putShort(4,(short)4).putShort(6,(short)10)
                .putShort(8,(short)5).array());
        write(out,0xd3ac89,new byte[22]);
        write(out,0xd38c89,name("GLYPH001"),ByteBuffer.allocate(20).putShort(0,(short)10)
                .putShort(8,(short)index).putShort(18,(short)4).array());
        write(out,0xd3ee89,hex("80"));
        write(out,0xd3ee89,hex("8080ff"));
        write(out,0xd3a989,name("TESTFONT"));
        return new ByteArrayInputStream(out.toByteArray());
    }
    private static InputStream alias() throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a88a,name("TESTNAME"));
        write(out,0xd3a78a,hex("1901"));
        write(out,0xd38c8a,name("TESTFONT"),name("TESTPAGE"),new byte[9]);
        write(out,0xd3a98a,name("TESTNAME"));
        return new ByteArrayInputStream(out.toByteArray());
    }
    private static InputStream document(boolean alias) throws IOException {
        var in=new ByteArrayInputStream(AfpFixtures.textPage(List.of(new AfpFixtures.Line(1,1,new byte[]{1}))));
        var out=new ByteArrayOutputStream();
        StructuredField f;
        while ((f=StructuredField.read(in))!=null) {
            if (f.identifier()==0xd3a9c9) {
                if (alias) write(out,0xd3ab8a,hex("00120c028400"),name("TESTNAME"),hex("04240502"));
                else write(out,0xd3ab8a,hex("001e0c028600"),name("TESTFONT"),hex("0c028500"),name("TESTPAGE"),hex("04240502"));
            }
            if (f.identifier()==0xd3ee9b) write(out,0xd3ee9b,hex("2bd304c7006404d300c803f10204da4141"));
            else f.write(out);
        }
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test void drawsOriginalMaskThroughBothMappingsAndBackends() throws IOException {
        var font=FocaRasterFont.read(font(0),codePage(3));
        var reader=AfpPageReader.withRasterFonts(Map.of(font.key(),font,font.alias(alias()),font),DocumentLimits.DEFAULT);
        for (boolean alias:new boolean[]{true,false}) {
            var pages=new ArrayList<PageModel>();
            reader.read(document(alias),pages::add);
            var page=pages.getFirst();
            assertEquals(2,page.marks().size());
            var second=assertInstanceOf(PageModel.Positioned.class,page.marks().get(1));
            assertEquals(27,second.state().transform().e(),1e-8);
            var svg=new StringWriter();
            new SvgRenderer(svg).render(page);
            String output=svg.toString();
            assertFalse(output.contains("<text"));
            String encoded=output.split("base64,")[1].split("\"")[0];
            var mask=javax.imageio.ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(encoded)));
            assertEquals(0xff000000,mask.getRGB(0,0));
            assertEquals(0,mask.getRGB(7,0));
            assertEquals(0xff000000,mask.getRGB(7,3));
            var image=new BufferedImage(400,600,BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            try {
                g.scale(10,10);
                new Java2DRenderer(g).render(page);
            } finally { g.dispose(); }
            assertEquals(0xff000000,image.getRGB(241,469));
            assertEquals(0,image.getRGB(262,469));
            assertEquals(0xff000000,image.getRGB(262,478));
            assertEquals(0xff000000,image.getRGB(271,469));
        }
    }

    @Test void checksMetricsFlagsAndRejectsBadResources() throws IOException {
        var font=FocaRasterFont.read(font(0),codePage(3));
        assertEquals(0,font.resolve(66,null).advance());
        assertEquals(1.5,font.resolve(64,null).advance());
        assertEquals(2,font.resolve(64,2.0).advance());
        assertNull(font.resolve(64,null).mask());
        assertThrows(IOException.class,()->font.resolve(99,null));
        assertThrows(IOException.class,()->FocaRasterFont.read(font(1),codePage(3)));
        assertThrows(IOException.class,()->FocaRasterFont.read(font(0),codePage(2)));
        var reader=AfpPageReader.withRasterFonts(Map.of(font.key(),font),new DocumentLimits(63,1000));
        assertThrows(IOException.class,()->reader.read(document(false),page->fail()));
    }
}
