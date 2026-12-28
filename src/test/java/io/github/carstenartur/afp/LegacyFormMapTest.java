package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.Charset;
import io.github.carstenartur.afp.render.PageModel;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LegacyFormMapTest {
    private static final String NAME="c1c2c3c4c5c6c7c8";
    private static final String OTHER="c9d1d2d3d4d5d6d7";
    private static final String ANY="ffff000000000000";
    private static final String STAMP="11620140f9f8f2f0f1f0f9f1f8f0f0f0f0";
    private static final String REPLACE="0c020100"+OTHER;

    private static void write(ByteArrayOutputStream out,int id,String body) throws IOException {
        new StructuredField(id,0,0,HexFormat.of().parseHex(body)).write(out);
    }

    private static byte[] document(String group,String end,String beginForm,String endForm) throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a8c6,group);
        write(out,0xd3a8ce,NAME+"00000a21fe00000000000000");
        write(out,0xd3a8cd,"");
        write(out,0xd3a8cc,NAME);
        if (beginForm!=null) write(out,0xd3a8c5,beginForm);
        write(out,0xd3b1af,"010a000000000000000000");
        write(out,0xd3a688,"00000960096000070000090000000000");
        write(out,0xd3a288,"000100010001");
        write(out,0xd3a788,"01ff0e00");
        if (endForm!=null) write(out,0xd3a9c5,endForm);
        write(out,0xd3a9cc,NAME);
        write(out,0xd3a9cd,"");
        write(out,0xd3a9ce,NAME);
        write(out,0xd3a9c6,end);
        write(out,0xd3a8a8,"");
        write(out,0xd3abcc,NAME);
        write(out,0xd3a8af,"");
        write(out,0xd3a8c9,"");
        write(out,0xd3a6af,"000009600960000700000900000000");
        write(out,0xd3a9c9,"");
        write(out,0xd3a9af,"");
        write(out,0xd3a9a8,"");
        return out.toByteArray();
    }

    private static void check(byte[] input) throws IOException {
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(input),pages::add);
        assertEquals(1,pages.size());
        var index=PreviewIndex.read(new ByteArrayInputStream(input),null);
        assertEquals(1,index.count());
        assertEquals(input.length-9,index.page(0).start()+index.page(0).length());
    }

    private static void reject(byte[] input) {
        assertThrows(IOException.class,()->new AfpPageReader().read(new ByteArrayInputStream(input),
                page->fail("Unexpected page")));
        assertThrows(IOException.class,()->PreviewIndex.read(new ByteArrayInputStream(input),null));
    }

    @Test void acceptsPairedFormEnvironmentAndPreservesPageOffsets() throws IOException {
        check(document(NAME,NAME,null,null));
        check(document(NAME+STAMP+REPLACE+"05028300c1"+"05028300c2",ANY,"",""));
        check(document(NAME+REPLACE,OTHER,NAME,NAME));
        check(document(NAME+REPLACE,NAME+REPLACE,NAME,ANY));
        check(document(NAME,"",NAME,""));
    }

    @Test void rejectsUnpairedOrMismatchedFormEnvironment() throws IOException {
        reject(document(NAME,NAME,"",null));
        reject(document(NAME,NAME,null,""));
        reject(document(NAME,NAME,NAME,OTHER));
        reject(document(NAME,NAME,"01",""));
        reject(document(NAME,NAME,NAME,ANY+"00"));
    }

    @Test void rejectsIncorrectResourceGroupNamesAndMalformedMetadata() throws IOException {
        reject(document(NAME+REPLACE,NAME,"",""));
        reject(document(NAME,NAME+REPLACE,"",""));
        for (String invalid:List.of("00","0202","05028300","0502831000","0203","036201",
                REPLACE+REPLACE,STAMP+STAMP,STAMP.substring(0,32)+"00","116202"+STAMP.substring(6)))
            reject(document(NAME+invalid,ANY,"",""));
    }

    private static String mapping(String name,int id,String triplets) {
        String body="0c028e00"+name+"042405"+HexFormat.of().toHexDigits((byte)id)+triplets;
        return HexFormat.of().toHexDigits((short)(2+body.length()/2))+body;
    }

    @Test void acceptsExplicitDefaultFontSectionAndTextAxesPerGroup() throws IOException {
        String defaults="03250004260000061d00002d00";
        byte[] body=HexFormat.of().parseHex(mapping(NAME,1,defaults)+mapping(OTHER,2,defaults));
        assertEquals(Map.of(1,"ABCDEFGH",2,"IJKLMNOP"),CodedFontMapping.read(body,Charset.forName("IBM037")));
        assertEquals(CodedFontMapping.readReferences(body,Charset.forName("IBM037")),CodedFontMapping.parse(body,null));
    }

    @Test void rejectsUnsupportedOrDuplicateFontSectionAndTextAxes() {
        for (String invalid:List.of("0225","04250000","032541","032500032500","021d",
                "061d2d005a00","061d00000000","061d00002d00061d00002d00")) {
            byte[] body=HexFormat.of().parseHex(mapping(NAME,1,invalid));
            assertThrows(IOException.class,()->CodedFontMapping.read(body,Charset.forName("IBM037")));
        }
    }

    @Test void wrappedFormValidatesInnerNameSeparately() throws IOException {
        var forms=new FormResources(io.github.carstenartur.afp.model.DocumentLimits.DEFAULT.newBudget());
        forms.route(field(0xd3a8ce,NAME+"00000a21fe00000000000000"));
        forms.route(field(0xd3a8cd,OTHER));
        assertThrows(IOException.class,()->forms.route(field(0xd3a9cd,NAME)));
    }

    private static StructuredField field(int id,String hex) {
        return new StructuredField(id,0,0,HexFormat.of().parseHex(hex));
    }

    @Test void commentOnlySegmentsRemainScopedToTheirEnvelope() throws IOException {
        String comment="0601ffff035204654142";
        var out=new ByteArrayOutputStream();
        write(out,0xd3a8c6,NAME+comment);
        write(out,0xd3a8ce,NAME+"00000a21fb00000000000000"+comment);
        write(out,0xd3a85f,OTHER+"0365c1");
        write(out,0xd3a95f,OTHER);
        write(out,0xd3a9ce,NAME);
        write(out,0xd3a9c6,"");
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(out.toByteArray()));
        new AfpPageReader().read(InputStream.nullInputStream(),p->fail("Unexpected page"),library);
        for (String invalid:List.of("0365","030100","0601ffff0352"+comment))
            assertThrows(IOException.class,()->new ResourceGroupName(HexFormat.of().parseHex(NAME+invalid)));
        var forms=new FormResources(io.github.carstenartur.afp.model.DocumentLimits.DEFAULT.newBudget());
        forms.route(field(0xd3a8ce,NAME+"00000a21fb00000000000000"));
        forms.route(field(0xd3a85f,OTHER));
        forms.route(field(0xd3a95f,OTHER));
        assertThrows(IOException.class,()->forms.route(field(0xd3a9ce,NAME)));
    }
}
