package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.PageModel;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FormResourcesTest {
    private static StructuredField field(int id,String hex) {
        return new StructuredField(id,0,0,HexFormat.of().parseHex(hex));
    }

    @Test void mappingsArePageLocalAndValidateSignedOffsets() throws IOException {
        var forms=new FormResources(DocumentLimits.DEFAULT.newBudget());
        String name="c1c2c3c4c5c6c7c8";
        forms.route(field(0xd3a8ce,name+"00000a21fc00000000000000"));
        forms.route(field(0xd3a8df,name));
        forms.route(field(0xd3a8c9,""));
        forms.route(field(0xd3a9df,""));
        forms.route(field(0xd3a9ce,""));
        var page=forms.new Page();
        var mapping=HexFormat.of().parseHex("0012042402030c028400"+name);
        var include=HexFormat.of().parseHex(name+"000000000000");
        var geometry=new PageGeometry(600,800,.3,.24);
        page.map(mapping);
        assertEquals(0xd3a8c9,page.include(include,geometry).fields().getFirst().identifier());
        assertThrows(IOException.class,()->page.map(mapping));
        assertThrows(IOException.class,()->forms.new Page().include(include,geometry));
        include[8]=1;
        assertThrows(IOException.class,()->page.include(include,geometry));
        mapping[17]++;
        assertThrows(IOException.class,()->forms.new Page().map(mapping));
    }

    @Test void mediumMapChecksExplicitAndOmittedNames() throws IOException {
        for (String end:List.of("","0102030405060708")) {
            var forms=new FormResources(DocumentLimits.DEFAULT.newBudget());
            forms.route(field(0xd3a8ce,"c1c2c3c4c5c6c7c800000a21fe00000000000000"));
            forms.route(field(0xd3a8cd,""));
            forms.route(field(0xd3a8cc,"0102030405060708"));
            forms.route(field(0xd3a9cc,end));
            forms.route(field(0xd3a9cd,""));
            forms.route(field(0xd3a9ce,""));
            assertNull(forms.route(field(0xd3abcc,"0102030405060708")));
            assertThrows(IOException.class,()->forms.route(field(0xd3abcc,"1102030405060708")));
        }
    }

    @Test void explicitLineIncrementRestoresInlineMargin() throws IOException {
        var placement=new TextPlacement(0.5,0.25) {};
        PtocaReader.read(HexFormat.of().parseHex("2bd30475000004d3006404c7005004c1000804d1001002d8"),placement);
        assertEquals(4.0,placement.inline);
        assertEquals(29.0,placement.baseline);
        assertThrows(IOException.class,()->PtocaReader.read(HexFormat.of().parseHex("2bd304d0ffff"),placement));
    }

    private static byte[] document(String data) throws IOException {
        var out=new ByteArrayOutputStream();
        String name="c1c2c3c4c5c6c7c8";
        for (var item:List.of(field(0xd3a8a8,""),field(0xd3a8af,""),field(0xd3a8c9,""),
                field(0xd3a6af,"000009600960000700000900000000"),field(0xd3a9c9,""),
                field(0xd3a8eb,name),field(0xd3a8c7,""),
                field(0xd3a66b,"034301084b000009600960094c02000700000900"),
                field(0xd3ac6b,"011700001400002800002d000000000000000000002d0001"),
                field(0xd3abeb,"0005030400"),field(0xd3a6eb,"00000bb80bb8ffffffff00001c00ff000010ffff01ffff"),
                field(0xd3a9c7,""),field(0xd3eeeb,"800001000100001200120000000000"+data),
                field(0xd3a9eb,name),field(0xd3a9af,""),field(0xd3a9a8,""))) item.write(out);
        return out.toByteArray();
    }

    @Test void matrixIsIdenticalInBothReadersAndRejectsUnsupportedData() throws IOException {
        var input=document("31323334");
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(input),pages::add);
        new PreviewReader(" ".repeat(256),10,6).read(new ByteArrayInputStream(input),pages::add);
        assertEquals(2,pages.size());
        assertEquals(pages.getFirst(),pages.getLast());
        var path=assertInstanceOf(PageModel.Path.class,pages.getFirst().marks().getFirst());
        var origin=assertInstanceOf(PageModel.Move.class,path.segments().getFirst());
        assertEquals(6.24,origin.x(),1e-8);
        assertEquals(12.24,origin.y(),1e-8);
        for (String invalid:List.of("ff","31".repeat(37)))
            assertThrows(IOException.class,()->new AfpPageReader().read(new ByteArrayInputStream(document(invalid)),pages::add));
        assertEquals(2,pages.size());
    }

    private static byte[] overlayDocument(String origin) throws IOException {
        var out = new ByteArrayOutputStream();
        String name = "c1c2c3c4c5c6c7c8";
        String rule = "2bd304c7000a04d3001407e40064000a00";
        for (var item : List.of(
                field(0xd3a8c6,name),field(0xd3a8ce,name+"00000a21fc00000000000000"),
                field(0xd3a8df,name),field(0xd3a8c9,""),
                field(0xd3a6af,"00000bb80bb8000700000900000000"),
                field(0xd3b19b,"00000bb80bb80007000009000000"),field(0xd3a9c9,""),
                field(0xd3a89b,""),field(0xd3ee9b,rule),field(0xd3a99b,""),
                field(0xd3a9df,name),field(0xd3a9ce,name),field(0xd3a9c6,name),
                field(0xd3a8a8,""),field(0xd3a8af,""),field(0xd3a8c9,""),
                field(0xd3abd8,"0012042402010c028400"+name+"00120c028400"+name+"04240202"),
                field(0xd3a6af,"0000096012c0000700000900000000"),field(0xd3a9c9,""),
                field(0xd3afd8,name+origin),field(0xd3afd8,name+"000000000000"),
                field(0xd3a89b,""),field(0xd3ee9b,rule),field(0xd3a99b,""),
                field(0xd3a9af,""),field(0xd3a9a8,""))) item.write(out);
        return out.toByteArray();
    }

    private static PageModel renderOverlay(byte[] data, boolean preview) throws IOException {
        var pages = new ArrayList<PageModel>();
        if (preview) {
            var index = PreviewIndex.read(new ByteArrayInputStream(data), new PreviewIndex.Fonts() {
                @Override public void register(String alias,byte[] font) { fail("Unexpected font"); }
                @Override public double measure(String alias,double size,String text) { return fail("Unexpected text"); }
            });
            var range = index.page(0);
            new PreviewReader(" ".repeat(256),10,6).read(
                    new ByteArrayInputStream(data,range.start(),range.length()),pages::add,index);
        } else {
            new AfpPageReader().read(new ByteArrayInputStream(data),pages::add);
        }
        assertEquals(1,pages.size());
        return pages.getFirst();
    }

    @Test void namedOverlayUsesOuterResourceAndChecksInnerEndName() throws IOException {
        var original=overlayDocument("0000640000c82d00");
        for (boolean mismatch : List.of(false,true)) {
            var out=new ByteArrayOutputStream();
            var in=new ByteArrayInputStream(original);
            for (StructuredField f; (f=StructuredField.read(in))!=null;) {
                if (f.identifier()==0xd3a8df || (!mismatch && f.identifier()==0xd3a9df))
                    f=field(f.identifier(),"40404040404040f0");
                f.write(out);
            }
            for (boolean preview : List.of(true,false)) {
                if (mismatch) assertThrows(IOException.class,()->renderOverlay(out.toByteArray(),preview));
                else assertEquals(renderOverlay(original,preview),renderOverlay(out.toByteArray(),preview));
            }
        }
    }

    @Test void environmentOnlyOverlayPreservesOuterPage() throws IOException {
        var in=new ByteArrayInputStream(overlayDocument("0000640000c8"));
        var out=new ByteArrayOutputStream();
        boolean overlay=false;
        for (StructuredField f; (f=StructuredField.read(in))!=null;) {
            if (f.identifier()==0xd3a8df) overlay=true;
            if (f.identifier()==0xd3a9df) overlay=false;
            if (overlay && (f.identifier()==0xd3a89b || f.identifier()==0xd3ee9b || f.identifier()==0xd3a99b))
                continue;
            f.write(out);
        }
        var page=renderOverlay(out.toByteArray(),false);
        assertEquals(1,page.marks().size());
        assertEquals(page,renderOverlay(out.toByteArray(),true));
    }

    @Test void placementsUsePageUnitsAndRestoreOuterScope() throws IOException {
        var rotations = List.of("0000","2d00","5a00","8700");
        double[][] expected = {{32.4,36},{24,32.4},{27.6,24},{36,27.6}};
        for (int i=0; i<4; i++) {
            var data = overlayDocument("0000640000c8"+rotations.get(i));
            var model = renderOverlay(data,false);
            assertEquals(model,renderOverlay(data,true));
            assertEquals(3,model.marks().size());
            var placed = assertInstanceOf(PageModel.Positioned.class,model.marks().getFirst());
            var local = assertInstanceOf(PageModel.Line.class,placed.mark());
            assertEquals(local,model.marks().get(1));
            var start = placed.state().transform().apply(local.x1(),local.y1());
            assertEquals(expected[i][0],start.x(),1e-8);
            assertEquals(expected[i][1],start.y(),1e-8);
            var outer = assertInstanceOf(PageModel.Line.class,model.marks().getLast());
            assertEquals(3,outer.x1(),1e-8);
            assertEquals(3.75,outer.y1(),1e-8);
        }
    }

    @Test void signedOriginsAndMalformedIncludes() throws IOException {
        for (boolean preview : List.of(true,false)) {
            var model = renderOverlay(overlayDocument("fffff6ffffec"),preview);
            var mark = assertInstanceOf(PageModel.Positioned.class,model.marks().getFirst());
            assertEquals(-3,mark.state().transform().e(),1e-8);
            assertEquals(-3,mark.state().transform().f(),1e-8);
            for (String invalid : List.of("ffffff000000","000000ffffff","ff7fff000000","000000008000",
                    "00000000000001","0000000000002d01","000000000000000000"))
                assertThrows(IOException.class,()->renderOverlay(overlayDocument(invalid),preview),invalid);
        }
    }

    @Test void mixedOverlayKeepsImageBarcodeAndRuleOrder() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var source = new ByteArrayInputStream(overlayDocument("0000640000c82d00"))) {
            for (StructuredField f; (f = StructuredField.read(source)) != null; ) {
                if (f.identifier() == 0xd3a9df) {
                    field(0xd3a8fb,"").write(out);
                    field(0xd3eefb,"70009101ff94090002d002d000020001950203019601189b080001000000080808fe920006ff00000000ff93007100").write(out);
                    field(0xd3a9fb,"").write(out);
                    var stream = new ByteArrayInputStream(document("31323334"));
                    boolean copy = false;
                    for (StructuredField b; (b = StructuredField.read(stream)) != null; ) {
                        if (b.identifier() == 0xd3a8eb) copy = true;
                        if (copy) b.write(out);
                        if (b.identifier() == 0xd3a9eb) break;
                    }
                }
                f.write(out);
            }
        }
        for (boolean preview : List.of(true,false)) {
            var marks = renderOverlay(out.toByteArray(),preview).marks();
            assertEquals(7,marks.size());
            for (int i=0; i<3; i++) {
                var placed = assertInstanceOf(PageModel.Positioned.class,marks.get(i));
                assertEquals(30,placed.state().transform().e(),1e-8);
                assertEquals(1,placed.state().transform().b(),1e-8);
                if (i == 1) {
                    var image = assertInstanceOf(PageModel.Image.class,placed.mark());
                    assertArrayEquals(new int[]{0xffff0000,0xff0000ff},image.argb());
                    assertArrayEquals(image.argb(),assertInstanceOf(PageModel.Image.class,marks.get(4)).argb());
                } else {
                    assertEquals(marks.get(i+3),placed.mark());
                }
            }
            assertInstanceOf(PageModel.Path.class,marks.get(5));
            assertInstanceOf(PageModel.Line.class,marks.get(6));
        }
    }
}
