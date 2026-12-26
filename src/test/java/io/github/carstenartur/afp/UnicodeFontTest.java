package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.PageModel;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

class UnicodeFontTest {
    private static final String CJK="Noto Sans CJK SC";
    private static final String LATIN="DejaVu Sans";
    private static final Path TTC=Path.of("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc");
    private static final Path TTF=Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf");
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s); }
    private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_16BE); }
    private static byte[] join(byte[]... parts) {
        var out=new ByteArrayOutputStream();
        for (byte[] part:parts) out.writeBytes(part);
        return out.toByteArray();
    }
    private static byte[] name(int type,String value) {
        byte[] text=utf(value);
        return join(new byte[]{(byte)(text.length+4),2,(byte)type,0},text);
    }
    private static byte[] classification(boolean collection) {
        return join(hex("181000410000540006072b1200040101"),new byte[]{(byte)(collection ? 53 : 51)},new byte[7]);
    }
    private static void embed(DataObjectFonts fonts,Path path,String base,String link) throws IOException {
        Assumptions.assumeTrue(Files.isRegularFile(path),path.toString());
        boolean collection=path.equals(TTC);
        byte[] type=classification(collection);
        fonts.begin(join(new byte[20],type,hex("0601000004b0"),name(collection ? 0x6e : 1,base),
                link==null ? new byte[0] : name(0x7e,link)));
        var id=hex("d6c3f0f0f0f0f0f1");
        fonts.field(new StructuredField(0xd3a892,0,0,join(id,type)));
        try (var input=Files.newInputStream(path)) {
            byte[] chunk;
            while ((chunk=input.readNBytes(32000)).length!=0)
                fonts.field(new StructuredField(0xd3ee92,0,0,chunk));
        }
        fonts.field(new StructuredField(0xd3a992,0,0,id));
        fonts.end();
    }
    private static UnicodeFace map(DataObjectFonts fonts,String name,int angle) throws IOException {
        var group=join(new byte[2],hex("0601000004b0"),name(0xde,name),hex("0502be0001"),
                classification(false),hex("108b002000f000000000000300010000"));
        ByteBuffer.wrap(group).putShort(0,(short)group.length).putShort(group.length-8,(short)(angle*128));
        Map<Integer,FocaFace> selected=new HashMap<>();
        fonts.map(group,selected,Set.of());
        return assertInstanceOf(UnicodeFace.class,selected.get(1));
    }

    @Test void linksForwardToCollectionAndUsesVerticalMetrics() throws IOException {
        var fonts=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget());
        embed(fonts,TTF,LATIN,CJK);
        assertThrows(UnresolvedFontException.class,()->map(fonts,LATIN,0));
        embed(fonts,TTC,CJK,null);
        var base=map(fonts,LATIN,0);
        var horizontal=map(fonts,CJK,0);
        assertEquals(horizontal.resolve('漢',null),base.resolve('漢',null));
        assertNotEquals(horizontal.resolve('A',null),base.resolve('A',null));
        var down=map(fonts,CJK,270).resolve('A',null);
        var up=map(fonts,CJK,90).resolve('A',null);
        assertEquals(12,down.advance(),1e-6);
        assertEquals(12,up.advance(),1e-6);
        assertNotEquals(horizontal.resolve('A',null).advance(),down.advance());
        assertNotEquals(down.mask(),up.mask());
        assertThrows(IOException.class,()->map(fonts,LATIN,90).resolve('A',null));
        assertThrows(UnresolvedFontException.class,()->map(fonts,"Noto Sans CJK JP",0));
    }

    private static byte[] uct(String value,int flags,int bidi) {
        var data=utf(value);
        return ByteBuffer.allocate(18+data.length).put(hex("2bd3106a0100")).putShort((short)data.length)
                .put((byte)flags).put((byte)0).put((byte)bidi).put((byte)1).putInt(0)
                .putShort((short)100).put(data).array();
    }

    @Test void shapesArabicNormalizesAndPreservesCursor() throws IOException {
        var budget=DocumentLimits.DEFAULT.newBudget();
        var fonts=new DataObjectFonts(budget);
        embed(fonts,TTF,LATIN,null);
        var face=map(fonts,LATIN,0);
        assertEquals(face.shape(utf("é"),0,4,null),face.shape(utf("e\u0301"),0,4,null));
        var arabic=face.shape(utf("سلام"),0,2,null);
        assertTrue(arabic.rtl());
        double unjoined=0;
        for (int c:"سلام".codePoints().toArray()) unjoined+=face.resolve(c,null).advance();
        assertNotEquals(unjoined,arabic.glyph().advance(),0.01);
        var text=new PtocaTextInterpreter(null,1,1);
        text.nativeFonts(Map.of(1,face),budget);
        text.selectFont(1);
        text.absoluteInline(10);
        text.absoluteBaseline(16);
        PtocaReader.read(join(uct("سلام",0x50,5),uct("A",0,4)),text);
        var marks=text.resolvedMarks();
        assertEquals(2,marks.size());
        var first=assertInstanceOf(PageModel.Positioned.class,marks.getFirst());
        assertEquals(100-arabic.glyph().advance(),first.state().transform().e(),1e-6);
        assertEquals(10,assertInstanceOf(PageModel.Positioned.class,marks.getLast()).state().transform().e());
        assertThrows(IOException.class,()->PtocaReader.read(Arrays.copyOf(uct("A",0,4),19),text));
        assertEquals(2,text.resolvedMarks().size());
    }

    @Test void externalFontsAndVerticalAlternates() throws IOException {
        Assumptions.assumeTrue(Files.isRegularFile(TTC) && Files.isRegularFile(TTF));
        var library=FontLibrary.load(List.of(TTC,TTF),DocumentLimits.DEFAULT);
        var sc=library.find(CJK);
        assertEquals(CJK,sc.font().getFontName(Locale.ENGLISH));
        int normal=sc.font().createGlyphVector(new java.awt.font.FontRenderContext(null,true,true),"、").getGlyphCode(0);
        int vertical=sc.metrics().verticalGlyph(normal);
        assertNotEquals(normal,vertical);
        var fonts=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library);
        embed(fonts,TTF,LATIN,CJK);
        assertEquals(map(fonts,CJK,0).resolve('漢',null),map(fonts,LATIN,0).resolve('漢',null));
        var glyph=map(fonts,CJK,270).resolve('、',null);
        assertEquals(12,glyph.advance(),1e-6);
        assertNotNull(glyph.mask());
        assertThrows(IOException.class,()->FontLibrary.load(List.of(TTF),new DocumentLimits(1,100)));
        assertThrows(IOException.class,()->FontLibrary.load(List.of(TTF,TTF),DocumentLimits.DEFAULT));
        assertNull(library.find("../unknown.ttf"));
    }

    @Test void verticalExtensionLookupUsesRangeCoverageAndRejectsBadOffsets() throws IOException {
        // GSUB 1.0, DFLT, default language, vert, extension -> single format 1.
        var table=ByteBuffer.wrap(hex("00010000000a001e002c"
                +"000144464c540008000400000000ffff00010000"
                +"0001766572740008000000010000"
                +"000100040007000000010008"
                +"0001000100000008"
                +"00010006000200020001000300050000"));
        var lookup=new VerticalSubstitution(table);
        assertEquals(6,lookup.apply(4,10));
        assertEquals(9,lookup.apply(9,10));
        assertThrows(IOException.class,()->lookup.apply(4,6));
        table.putInt(60,Integer.MAX_VALUE);
        assertThrows(IOException.class,()->lookup.apply(4,10));
    }

    @Test void localizedFullNamesUseUnicodeRecords() throws IOException {
        var localized=utf("書体見本");
        var table=ByteBuffer.wrap(join(hex("00000002001e000300010411000400080000000300010409000100080008"),
                localized,utf("Test")));
        assertEquals(Set.of("書体見本"),VerticalMetrics.fullNames(table));
        assertEquals(FontLibrary.key("é"),FontLibrary.key("e\u0301"));
    }

    @Test void combinesOnlyCompatibleRuns() throws IOException {
        var budget=DocumentLimits.DEFAULT.newBudget();
        var fonts=new DataObjectFonts(budget);
        embed(fonts,TTF,LATIN,null);
        var face=map(fonts,LATIN,0);
        var text=new PtocaTextInterpreter(null,1,1);
        text.nativeFonts(Map.of(1,face),budget);
        text.selectFont(1);
        text.absoluteInline(10);
        text.absoluteBaseline(16);
        var runs=new PtocaReader.Runs();
        PtocaReader.read(uct("سل",0,5),text,runs);
        PtocaReader.read(join(uct("ام",0,5),hex("2bd304c60050"),uct("A",0,4)),text,runs);
        runs.flush(text);
        var result=text.resolvedMarks();
        assertEquals(2,result.size());
        var first=assertInstanceOf(PageModel.Positioned.class,result.getFirst());
        assertEquals(face.shape(utf("سلام"),0,5,null).glyph().mask(),first.mark());
        assertEquals(80,assertInstanceOf(PageModel.Positioned.class,result.getLast()).state().transform().e());
        assertThrows(IOException.class,()->PtocaReader.read(join(Arrays.copyOf(uct("x",0,4),18),hex("d800")),text,runs));
    }

    @Test void readsComplexTextThroughAfpPageReader() throws IOException {
        var dir=System.getProperty("afp.sfnt");
        Assumptions.assumeTrue(dir!=null);
        var out=new ByteArrayOutputStream();
        var external=new ByteArrayOutputStream();
        boolean document=false;
        try (var in=Files.newInputStream(Path.of(dir,"tt.afp"))) {
            StructuredField field;
            while ((field=StructuredField.read(in))!=null) {
                if (field.identifier()==0xd3ee9b) {
                    var prefix=hex("2bd304d300c804c7006403f001");
                    field=new StructuredField(0xd3ee9b,0,0,join(prefix,uct("سلام",0,5),uct(" A",0,4)));
                }
                field.write(out);
                if (field.identifier()==0xd3a8a8) document=true;
                if (document) {
                    if (field.identifier()==0xd3ee9b) {
                        new StructuredField(0xd3ee9b,0,0,join(hex("2bd304d300c804c7006403f001"),uct("سل",0,5))).write(external);
                        new StructuredField(0xd3ee9b,0,0,join(uct("ام",0,5),uct(" A",0,4))).write(external);
                    } else field.write(external);
                }
            }
        }
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(out.toByteArray()),pages::add);
        var page=pages.getFirst();
        assertThrows(UnresolvedFontException.class,()->new AfpPageReader().read(
                new ByteArrayInputStream(external.toByteArray()),p->fail()));
        var library=FontLibrary.load(List.of(TTF),DocumentLimits.DEFAULT);
        var resolved=new ArrayList<PageModel>();
        new AfpPageReader().withFontLibrary(library).read(new ByteArrayInputStream(external.toByteArray()),resolved::add);
        assertEquals(pages,resolved);
        assertEquals(2,page.marks().size());
        var first=assertInstanceOf(PageModel.Positioned.class,page.marks().getFirst());
        var second=assertInstanceOf(PageModel.Positioned.class,page.marks().getLast());
        assertEquals(30,first.state().transform().e(),1e-6);
        assertTrue(second.state().transform().e()>30);
        var svg=new StringWriter();
        new io.github.carstenartur.afp.render.SvgRenderer(svg).render(page);
        assertEquals(2,svg.toString().split("<path",-1).length-1);
    }
}
