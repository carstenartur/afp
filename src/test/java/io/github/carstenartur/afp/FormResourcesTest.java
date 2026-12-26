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

    @Test void mappingsArePageLocalAndOffsetsRequireSupport() throws IOException {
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
        page.map(mapping);
        assertEquals(0xd3a8c9,page.include(include).getFirst().identifier());
        assertThrows(IOException.class,()->page.map(mapping));
        assertThrows(IOException.class,()->forms.new Page().include(include));
        include[9]=10;
        assertThrows(IOException.class,()->page.include(include));
        mapping[17]++;
        assertThrows(IOException.class,()->forms.new Page().map(mapping));
    }

    @Test void mediumMapChecksExplicitAndOmittedNames() throws IOException {
        for (String end:List.of("","0102030405060708")) {
            var forms=new FormResources(DocumentLimits.DEFAULT.newBudget());
            forms.route(field(0xd3a8ce,"c1c2c3c4c5c6c7c800000a21fe00000000000000"));
            forms.route(field(0xd3a8cc,"0102030405060708"));
            forms.route(field(0xd3a9cc,end));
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
        for (String invalid:List.of("41","31".repeat(37)))
            assertThrows(IOException.class,()->new AfpPageReader().read(new ByteArrayInputStream(document(invalid)),pages::add));
        assertEquals(2,pages.size());
    }
}
