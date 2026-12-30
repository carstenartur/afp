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

    @Test void processInkColorsOnlyThePlacedRasterGlyph() throws IOException {
        var reader=new PtocaTextInterpreter(Charset.forName("IBM500"),"mono",10,1,1);
        var font=FocaRasterFont.read(font(0),codePage(3));
        reader.nativeFonts(Map.of(1,font),DocumentLimits.DEFAULT.newBudget());
        PtocaReader.read(hex("2bd304c7000104d3000203f10110810004000000000808080800ff000003db410475000003da41"),reader);
        var marks=reader.resolvedMarks();
        var magenta=(PageModel.Image)((PageModel.Positioned)marks.getFirst()).mark();
        assertEquals(0x00ff0000,magenta.ink(0));
        assertEquals(0xffff00ff,magenta.pixel(0));
        assertEquals(0,magenta.alpha(1));
        var black=(PageModel.Image)((PageModel.Positioned)marks.getLast()).mark();
        assertSame(font.resolve(0x41,null).mask(),black);
        assertFalse(black.hasCmyk());
        assertEquals(0xff000000,black.pixel(0));
    }

    @Test void bareExternalFocaObjectsResolveInEitherOrder() throws IOException {
        for (boolean coded : List.of(true,false)) {
            var library = coded ? AfpResourceLibrary.read(alias(),codePage(3),font(0))
                                : AfpResourceLibrary.read(font(0),codePage(3));
            var pages=new ArrayList<PageModel>();
            new AfpPageReader().read(document(coded),pages::add,library);
            var expected=new ArrayList<PageModel>();
            var face=FocaRasterFont.read(font(0),codePage(3));
            AfpPageReader.withRasterFonts(Map.of(face.key(),face),DocumentLimits.DEFAULT)
                    .read(document(false),expected::add);
            assertEquals(2,pages.getFirst().marks().size());
            var svg=new StringWriter();
            new SvgRenderer(svg).render(pages.getFirst());
            var reference=new StringWriter();
            new SvgRenderer(reference).render(expected.getFirst());
            assertEquals(reference.toString(),svg.toString());

            byte[] data=document(coded).readAllBytes();
            var index=PreviewIndex.read(new ByteArrayInputStream(data),new PreviewIndex.Fonts() {
                public void register(String alias,byte[] font) { fail("Unexpected outline"); }
                public double measure(String alias,double size,String text) { return fail("Expected native metrics"); }
            },null,library);
            var range=index.page(0);
            var preview=new ArrayList<PageModel>();
            new PreviewReader(" ".repeat(256),10,6).read(
                    new ByteArrayInputStream(data,range.start(),range.length()),preview::add,index);
            var rendered=new StringWriter();
            new SvgRenderer(rendered).render(preview.getFirst());
            assertEquals(reference.toString(),rendered.toString());
        }
        var duplicate=AfpResourceLibrary.read(font(0),font(0),codePage(3));
        assertThrows(IOException.class,()->new AfpPageReader().read(document(false),p->fail(),duplicate));
        var truncated=font(0).readAllBytes();
        assertThrows(IOException.class,()->AfpResourceLibrary.read(
                new ByteArrayInputStream(truncated,0,truncated.length-1)));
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

    private static void resource(ByteArrayOutputStream out,String id,int type,InputStream data) throws IOException {
        write(out,0xd3a8ce,name(id),hex("00000a21"),new byte[]{(byte)type},new byte[7]);
        data.transferTo(out);
        write(out,0xd3a9ce,name(id));
    }

    private static InputStream embedded(InputStream set,String axes,boolean coded) throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a8c6,name("GROUP001"));
        resource(out,"TESTNAME",0x42,alias());
        resource(out,"TESTPAGE",0x41,codePage(3));
        resource(out,"TESTFONT",0x40,set);
        write(out,0xd3a9c6,name("GROUP001"));
        var doc=document(coded);
        StructuredField f;
        while ((f=StructuredField.read(doc))!=null) {
            if (f.identifier()==0xd3ee9b) write(out,f.identifier(),hex("2bd306f6"+axes),f.body());
            else f.write(out);
        }
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test void rotatesInlineFontsAndIsolatesReads() throws IOException {
        var reader=new AfpPageReader();
        String[] axes={"00002d00","2d005a00","5a008700","87000000"};
        int[][] expected={{24,48,3,0},{564,24,0,3},{588,744,-3,0},{48,768,0,-3}};
        for (int i=0;i<4;i++) {
            var pages=new ArrayList<PageModel>();
            reader.read(embedded(font(0),axes[i],i%2==0),pages::add);
            var marks=pages.getFirst().marks();
            assertEquals(2,marks.size());
            for (int j=0;j<2;j++) {
                var pos=assertInstanceOf(PageModel.Positioned.class,marks.get(j));
                assertInstanceOf(PageModel.Image.class,pos.mark());
                var t=pos.state().transform();
                assertEquals(expected[i][0]+j*expected[i][2],t.e(),1e-8);
                assertEquals(expected[i][1]+j*expected[i][3],t.f(),1e-8);
            }
        }
        assertThrows(IOException.class,()->reader.read(document(true),page->fail()));
        assertThrows(IOException.class,()->reader.read(embedded(font(0),"00005a00",true),page->fail()));
        assertThrows(IOException.class,()->reader.read(embedded(alias(),"00002d00",true),page->fail()));
    }

    private static InputStream outline(byte[] pfb,boolean corrupt) throws IOException {
        var out=new ByteArrayOutputStream();
        int length=10+pfb.length;
        byte[] data=ByteBuffer.allocate(length).putInt(length).putInt(0).putShort((short)2).put(pfb).array();
        for (int i=0;i<pfb.length;i++) data[4+i%4]+=pfb[i];
        if (corrupt) data[4]++;
        write(out,0xd3a889,name("TESTFONT"));
        write(out,0xd3a689,ByteBuffer.allocate(80).putShort(36,(short)120).array());
        write(out,0xd3a789,ByteBuffer.allocate(42).put(0,(byte)1).put(1,(byte)31)
                .put(4,(byte)2).put(5,(byte)2).putShort(6,(short)1000).putShort(8,(short)1000)
                .put(14,(byte)26).put(15,(byte)10).put(20,(byte)22).putInt(28,length)
                .put(35,(byte)12).putInt(36,16).putShort(40,(short)1).array());
        write(out,0xd3ae89,new byte[26]);
        write(out,0xd3ac89,new byte[22]);
        write(out,0xd38c89,name("GLYPH001"),hex("0258"));
        write(out,0xd3ab89,hex("0203"),name("GLYPH001"),hex("0000000e0241"));
        for (int i=0;i<length;i+=32000)
            write(out,0xd3ee89,Arrays.copyOfRange(data,i,Math.min(length,i+32000)));
        write(out,0xd3a989,name("TESTFONT"));
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test void rejectsBadOutlineChecksumBeforeDecoding() {
        var ex=assertThrows(IOException.class,()->new AfpPageReader().read(
                embedded(outline(new byte[]{1,2,3},true),"00002d00",true),page->fail()));
        assertTrue(ex.getMessage().contains("checksum"),ex.toString());
    }

    @Test void rendersEmbeddedType1AsRotatedPaths() throws IOException {
        var path=java.nio.file.Path.of("/usr/share/fonts/X11/Type1/NimbusSans-Regular.pfb");
        org.junit.jupiter.api.Assumptions.assumeTrue(java.nio.file.Files.isRegularFile(path));
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(embedded(outline(java.nio.file.Files.readAllBytes(path),false),
                "2d005a00",true),pages::add);
        var page=pages.getFirst();
        assertEquals(2,page.marks().size());
        var second=assertInstanceOf(PageModel.Positioned.class,page.marks().get(1));
        assertInstanceOf(PageModel.Path.class,second.mark());
        assertEquals(564,second.state().transform().e(),1e-8);
        assertEquals(31.2,second.state().transform().f(),1e-8);
        var svg=new StringWriter();
        new SvgRenderer(svg).render(page);
        assertTrue(svg.toString().contains("<path"));
        assertFalse(svg.toString().contains("<text"));
        var image=new BufferedImage(612,792,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try { new Java2DRenderer(g).render(page); } finally { g.dispose(); }
        assertTrue(Arrays.stream(image.getRGB(564,24,10,15,null,0,10)).anyMatch(pixel->pixel!=0));
    }

    @Test void mcfSelectsNativeStrikeByFnoIndex() throws IOException {
        var source=font(0);
        var out=new ByteArrayOutputStream();
        StructuredField f;
        while ((f=StructuredField.read(source))!=null) {
            switch (f.identifier()) {
                case 0xd3ae89 -> {
                    var groups=ByteBuffer.allocate(104);
                    for (int i=0;i<4;i++) {
                        groups.put(f.body()).putShort(26*i+2,(short)(i*0x2d00));
                        groups.put(26*i+12,(byte)((3-i)<<5));
                    }
                    write(out,f.identifier(),groups.array());
                }
                case 0xd3ac89 -> write(out,f.identifier(),new byte[88]);
                case 0xd38c89 -> {
                    for (int j=0;j<4;j++) write(out,f.identifier(),
                            ByteBuffer.wrap(f.body()).putShort(8,(short)(10+j)).array());
                }
                default -> f.write(out);
            }
        }
        for (int k=0;k<4;k++) {
            var stream=embedded(new ByteArrayInputStream(out.toByteArray()),"00002d00",true);
            var modified=new ByteArrayOutputStream();
            while ((f=StructuredField.read(stream))!=null) {
                if (f.identifier()==0xd3ab8a) write(modified,f.identifier(),
                        ByteBuffer.wrap(f.body()).putShort(0,(short)22).array(),new byte[]{4,38,(byte)(45*k),0});
                else f.write(modified);
            }
            var pages=new ArrayList<PageModel>();
            new AfpPageReader().read(new ByteArrayInputStream(modified.toByteArray()),pages::add);
            var second=assertInstanceOf(PageModel.Positioned.class,pages.getFirst().marks().get(1));
            assertEquals(24+0.3*(13-k),second.state().transform().e(),1e-8);
        }
        var single=FocaRasterFont.read(font(0),codePage(3));
        assertThrows(IOException.class,()->single.atRotation(90));
    }
}
