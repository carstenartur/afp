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
        var face=map(fonts,LATIN,270);
        var selected=face.explicitFont(sc.oid(),CJK);
        assertEquals(sc.font().getFontName(),selected.font().getFontName());
        assertThrows(IOException.class,()->face.explicitFont(sc.oid(),"Noto Sans CJK JP"));
        assertThrows(IOException.class,()->face.explicitFont(sc.oid(),null));
        assertEquals(glyph,face.explicitGlyph(selected,vertical));
        assertThrows(IOException.class,()->face.explicitGlyph(selected,selected.font().getNumGlyphs()));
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
        if (Boolean.getBoolean("afp.test.harfBuzz")) {
            pages.clear();
            resolved.clear();
            new AfpPageReader().withHarfBuzz().withOpenTypeLanguage("arab","ARA")
                    .read(new ByteArrayInputStream(out.toByteArray()),pages::add);
            new AfpPageReader().withOpenTypeLanguage("arab","ARA").withFontLibrary(library).withHarfBuzz()
                    .read(new ByteArrayInputStream(external.toByteArray()),resolved::add);
            assertEquals(2,pages.getFirst().marks().size());
            assertEquals(pages,resolved);
        }
        assertEquals(2,page.marks().size());
        var first=assertInstanceOf(PageModel.Positioned.class,page.marks().getFirst());
        var second=assertInstanceOf(PageModel.Positioned.class,page.marks().getLast());
        assertEquals(30,first.state().transform().e(),1e-6);
        assertTrue(second.state().transform().e()>30);
        var svg=new StringWriter();
        new io.github.carstenartur.afp.render.SvgRenderer(svg).render(page);
        assertEquals(2,svg.toString().split("<path",-1).length-1);
    }

    @Test void regionalGlyphsComeFromOnePhysicalFont() throws IOException {
        Assumptions.assumeTrue(Files.isRegularFile(TTC));
        var library=FontLibrary.load(List.of(TTC),DocumentLimits.DEFAULT);
        int hani=OpenTypeLanguage.tag("hani");
        var jp=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,
                new OpenTypeLanguage(hani,OpenTypeLanguage.tag("JAN")));
        var cn=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,
                new OpenTypeLanguage(hani,OpenTypeLanguage.tag("ZHS")));
        var jpText=map(jp,CJK,0).shape(utf("骨"),0,4,null);
        var cnText=map(cn,CJK,0).shape(utf("骨"),0,4,null);
        assertNotNull(jpText.glyph().mask());
        assertNotEquals(jpText.glyph().mask(),cnText.glyph().mask());
        assertEquals(cnText.glyph().advance(),jpText.glyph().advance(),0.01);
        for (int angle:new int[]{0,270}) {
            var japanese=map(jp,CJK,angle).resolve('骨',null);
            var chinese=map(cn,CJK,angle).resolve('骨',null);
            assertNotEquals(chinese.mask(),japanese.mask());
            assertEquals(chinese.advance(),japanese.advance());
        }
    }

    private static VerticalSubstitution contextual(int type,String rule) throws IOException {
        var prefix=hex("00010000000a001e002c000144464c540008000400000000ffff00010000"
                +"0001766572740008000000010000");
        var first=join(new byte[]{0,(byte)type},hex("000000010008"),hex(rule));
        byte[] directory=ByteBuffer.allocate(6).putShort((short)2).putShort((short)6)
                .putShort((short)(6+first.length)).array();
        var second=hex("0001000000010008000100060002000100010004");
        return new VerticalSubstitution(ByteBuffer.wrap(join(prefix,directory,first,second)));
    }

    @Test void matchesBacktrackInputAndLookahead() throws IOException {
        var lookup=contextual(6,"0003000100140001001a00010020000100000001"
                +"000100010003000100010004000100010005");
        int[] run={3,4,5,3,4,7,9,4,5};
        lookup.apply(run,10);
        assertArrayEquals(new int[]{3,6,5,3,4,7,9,4,5},run);
        var pair=contextual(5,"000300020001000e001400010001000100010003000100010004");
        int[] ids={1,4,3,4};
        pair.apply(ids,10);
        assertArrayEquals(new int[]{1,4,3,6},ids);
        var reverse=contextual(8,"00010010000100160001001c00010006000100010004000100010003000100010005");
        int[] back={3,4,5,4,5};
        reverse.apply(back,10);
        assertArrayEquals(new int[]{3,6,5,4,5},back);
    }

    @Test void oidMatchesModcaExample() {
        assertEquals("061f2b120004010583ffeeeef397bad4e690f7b395a8c39988a200bd8440000000",
                FontObjectId.encode(hex("ffeeddccbbaa99887766554433221100"),1000000));
    }

    private static byte[] glc(byte[] oid,int advance) {
        return ByteBuffer.allocate(12+oid.length).put(hex("2bd3")).put((byte)(10+oid.length))
                .put((byte)0x6d).putShort((short)advance).put((byte)oid.length).put((byte)0)
                .putInt(0).put(oid).array();
    }

    @Test void glyphChainGroupsUseOneOriginAndNeverRenderMetadataTwice() throws IOException {
        Assumptions.assumeTrue(Files.isRegularFile(TTF));
        var library=FontLibrary.load(List.of(TTF),DocumentLimits.DEFAULT);
        var budget=DocumentLimits.DEFAULT.newBudget();
        var face=map(new DataObjectFonts(budget,library),LATIN,0);
        var text=new PtocaTextInterpreter(null,0.5,0.25);
        text.nativeFonts(Map.of(1,face),budget);
        text.selectFont(1);
        text.absoluteInline(20);
        text.absoluteBaseline(100);
        var oid=hex(library.find(LATIN).oid());
        var first=hex("088b000000240025088d00000002000e088f00000004fffc");
        var last=hex("068b00000026068c00000020");
        var inherited=glc(new byte[0],0);
        assertThrows(IOException.class,()->PtocaReader.read(join(inherited,last),text));
        byte[] wrong=oid.clone();
        wrong[10]^=1;
        assertThrows(IOException.class,()->PtocaReader.read(join(glc(wrong,2),last),text));
        assertThrows(IOException.class,()->PtocaReader.read(join(glc(oid,2),first),text));
        assertThrows(IOException.class,()->PtocaReader.read(join(glc(oid,2),hex("088b000000240025068c00000000")),text));
        assertTrue(text.resolvedMarks().isEmpty());
        byte[] end=last.clone();
        end[7]=(byte)0x8d;
        var metadata=uct("ABC",0,4);
        PtocaReader.read(join(glc(oid,44),first,end,Arrays.copyOfRange(metadata,2,metadata.length),
                inherited,last),text);
        var marks=text.resolvedMarks();
        assertEquals(4,marks.size());
        double[][] xy={{11,24},{17,26},{26,25},{48,25}};
        for (int i=0;i<marks.size();i++) {
            var mark=assertInstanceOf(PageModel.Positioned.class,marks.get(i));
            assertEquals(xy[i][0],mark.state().transform().e());
            assertEquals(xy[i][1],mark.state().transform().f());
        }
        assertEquals(face.resolve('A',null).mask(),((PageModel.Positioned)marks.getFirst()).mark());
    }

    @Test void variableLengthLookupsRespectRunBoundaries() throws IOException {
        var multiple=contextual(2,"0001000e00010008000200060007000100010004");
        assertArrayEquals(new int[]{3,6,7,6,7,5},multiple.apply(new int[]{3,4,4,5},10));
        assertThrows(IOException.class,()->multiple.apply(new int[]{4},7));
        var ligature=contextual(4,"000100120001000800010004000800020005000100010004");
        assertArrayEquals(new int[]{8,8,4},ligature.apply(new int[]{4,5,4,5,4},10));
        assertThrows(IOException.class,()->contextual(2,"0001000a000100080000000100010004")
                .apply(new int[]{4},10));
    }

    @Test void acceptsEverySplitOfOneGlyphChainAndRejectsTruncation() throws IOException {
        byte[] prefix=glc(hex("060b2b12000401050101000000"),12);
        var metadata=uct("A",0,4);
        byte[] bytes=join(prefix,hex("068b00000024068d00000000068f0000ffff"),
                Arrays.copyOfRange(metadata,2,metadata.length));
        var result=new ArrayList<GlyphChain>();
        var listener=new PtocaReader.Listener() {
            @Override public void glyphChain(GlyphChain value) { result.add(value); }
        };
        PtocaReader.read(bytes,listener);
        var expected=List.copyOf(result);
        assertEquals("A",expected.getFirst().metadata());
        for (int cut=1;cut<bytes.length;cut++) {
            result.clear();
            var stream=new PtxStream(listener);
            stream.accept(Arrays.copyOf(bytes,cut));
            assertTrue(result.isEmpty());
            stream.accept(Arrays.copyOfRange(bytes,cut,bytes.length));
            stream.finish();
            assertEquals(expected,result);
            var truncated=new PtxStream(listener);
            truncated.accept(Arrays.copyOf(bytes,cut));
            assertThrows(IOException.class,truncated::finish);
        }
    }

    @Test void nativeShapingPreservesRunsAndPositions() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean("afp.test.harfBuzz"));
        var library=FontLibrary.load(List.of(TTF,TTC),DocumentLimits.DEFAULT);
        var fonts=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,new OpenTypeLanguage(0,0,true));
        var face=map(fonts,LATIN,0);
        double separate=face.shape(utf("A"),0,4,null).glyph().advance()+face.shape(utf("V"),0,4,null).glyph().advance();
        assertTrue(face.shape(utf("AV"),0,4,null).glyph().advance()<separate);
        var plain=map(new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,
                new OpenTypeLanguage(0,0,true,Map.of("kern",0,"liga",0))),LATIN,0);
        assertEquals(separate,plain.shape(utf("AV"),0,4,null).glyph().advance(),0.001);
        assertNotEquals(plain.shape(utf("ffi"),0,4,null),face.shape(utf("ffi"),0,4,null));
        assertThrows(IllegalArgumentException.class,()->new AfpPageReader().withHarfBuzz(Map.of("bad",1)));
        assertNotNull(map(fonts,LATIN,180).shape(utf("AV"),0,4,null).glyph().mask());
        var arabic=face.shape(utf("سلام"),0,2,null);
        assertTrue(arabic.rtl());
        assertTrue(arabic.glyph().advance()>0);
        assertNotNull(face.shape(utf("A سلام 123"),0,4,null).glyph().mask());
        assertEquals(face.shape(utf("é"),0,4,null),face.shape(utf("e\u0301"),0,4,null));
        assertNotNull(face.shape(utf("😀"),0,4,null).glyph().mask());
        assertThrows(IOException.class,()->face.shape(utf("漢"),0,4,null));
        var text=new PtocaTextInterpreter(null,1,1);
        text.nativeFonts(Map.of(1,face),DocumentLimits.DEFAULT.newBudget());
        text.selectFont(1);
        text.absoluteInline(0);
        text.absoluteBaseline(0);
        var stream=new PtxStream(text);
        stream.accept(uct("سل",0,5));
        stream.accept(uct("ام",0,5));
        stream.finish();
        assertEquals(1,text.resolvedMarks().size());
        assertEquals(arabic.glyph().mask(),assertInstanceOf(PageModel.Positioned.class,text.resolvedMarks().getFirst()).mark());
        var down=map(fonts,CJK,270).shape(utf("漢、"),0,4,null);
        var up=map(fonts,CJK,90).shape(utf("漢、"),0,4,null);
        assertEquals(24,down.glyph().advance(),0.001);
        assertEquals(down.glyph().advance(),up.glyph().advance(),0.001);
        assertNotEquals(down.glyph().mask(),up.glyph().mask());
        var variants=new HashSet<Object>();
        for (String tag:List.of("JAN","ZHS")) {
            var lang=new OpenTypeLanguage(OpenTypeLanguage.tag("hani"),OpenTypeLanguage.tag(tag),true);
            var reader=new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,lang);
            variants.add(map(reader,CJK,0).shape(utf("骨"),0,4,null).glyph().mask());
        }
        assertEquals(2,variants.size());
    }
    @Test void variableOutlinesAndColorLayers() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean("afp.test.harfBuzz"));
        var library=FontLibrary.load(List.of(Path.of("target/boxes.ttf")),DocumentLimits.DEFAULT);
        var normal=boxes(library,100,0);
        var wide=boxes(library,200,1);
        var a=normal.shape(utf("A"),0,4,null).glyph();
        var b=wide.shape(utf("A"),0,4,null).glyph();
        assertEquals(6,a.advance(),0.001);
        assertEquals(10.8,b.advance(),0.001);
        assertEquals(8.4,boxes(library,150,0).shape(utf("A"),0,4,null).glyph().advance(),0.001);
        assertEquals(0xffff0000,assertInstanceOf(PageModel.Path.class,a.mask()).fillArgb().intValue());
        assertEquals(0x800000ff,((PageModel.Path)a.overlays().getFirst()).fillArgb().intValue());
        assertEquals(0xff00ff00,assertInstanceOf(PageModel.Path.class,b.mask()).fillArgb().intValue());
        assertNotEquals(((PageModel.Path)a.mask()).segments(),((PageModel.Path)b.mask()).segments());
        assertThrows(IOException.class,()->boxes(library,100,2).shape(utf("A"),0,4,null));
        assertThrows(IllegalArgumentException.class,()->new AfpPageReader().withColorPalette(-1));
        assertThrows(IllegalArgumentException.class,()->new AfpPageReader().withFontVariations(Map.of("wdth",Double.NaN)));
        var text=new PtocaTextInterpreter(null,1,1);
        text.nativeFonts(Map.of(1,normal),DocumentLimits.DEFAULT.newBudget());
        text.selectFont(1);
        text.absoluteInline(1);
        text.absoluteBaseline(10);
        PtocaReader.read(uct("AB",0,4),text);
        var page=new PageModel(20,12,text.resolvedMarks());
        assertEquals(3,page.marks().size());
        var svg=new StringWriter();
        new io.github.carstenartur.afp.render.SvgRenderer(svg).render(page);
        assertTrue(svg.toString().contains("#ff0000"));
        assertTrue(svg.toString().contains("#0000ff"));
        var image=new java.awt.image.BufferedImage(20,12,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics=image.createGraphics();
        try { new io.github.carstenartur.afp.render.Java2DRenderer(graphics).render(page); }
        finally { graphics.dispose(); }
        assertEquals(0xffff0000,image.getRGB(4,5));
        assertEquals(0xff7f0080,image.getRGB(2,5));
        assertEquals(0xff000000,image.getRGB(8,5));
        assertEquals(b,wide.resolve('A',null));
        var trn=wide.resolveRun(new int[]{'A','B','A'},null);
        assertEquals(b,trn[2]);
        var oid=library.single().oid();
        text.glyphChain(new GlyphChain(24,oid,null,List.of(new GlyphChain.Placement(1,2,0)),null));
        assertEquals(5,text.resolvedMarks().size());
        var firstLayer=assertInstanceOf(PageModel.Positioned.class,text.resolvedMarks().get(3));
        assertEquals(a.mask(),firstLayer.mark());
        assertEquals(15,firstLayer.state().transform().e(),0.001);
        assertEquals(a.overlays().getFirst(),assertInstanceOf(PageModel.Positioned.class,
                text.resolvedMarks().get(4)).mark());
        var options=new OpenTypeLanguage(0,0,true,Map.of(),Map.of("wdth",150.0),0);
        var vertical=map(new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,options),"AFP Boxes Regular",270);
        assertEquals(1,vertical.resolve('A',null).overlays().size());
        assertEquals(vertical.resolve('A',null),vertical.shape(utf("A"),0,4,null).glyph());
    }

    private static UnicodeFace boxes(FontLibrary library,double width,int palette) throws IOException {
        var options=new OpenTypeLanguage(0,0,true,Map.of(),Map.of("wdth",width),palette);
        return map(new DataObjectFonts(DocumentLimits.DEFAULT.newBudget(),library,options),"AFP Boxes Regular",0);
    }
}
