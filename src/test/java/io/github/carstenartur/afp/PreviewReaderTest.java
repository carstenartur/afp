package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PreviewReaderTest {
    private static final Charset IBM500=Charset.forName("IBM500");

    private static PreviewReader preview() {
        var bytes=new byte[256];
        for (int i=0;i<256;i++) bytes[i]=(byte)i;
        return new PreviewReader(new String(bytes,IBM500),10,6);
    }

    private static void field(ByteArrayOutputStream out,int id,String hex) throws IOException {
        new StructuredField(id,0,0,HexFormat.of().parseHex(hex)).write(out);
    }

    private static List<PageModel> read(DocumentReader reader,byte[] input) throws IOException {
        var result=new ArrayList<PageModel>();
        reader.read(new ByteArrayInputStream(input),result::add);
        return result;
    }

    @Test void matchesJvmForSplitTextRulesAndRelativeMoves() throws IOException {
        var out=new ByteArrayOutputStream();
        field(out,0xd3a8a8,"");
        for (int i=0;i<2;i++) {
            field(out,0xd3a8af,"");
            field(out,0xd3a8c9,"");
            field(out,0xd3a6af,"00000bb80bb80009f6000ce4000000");
            field(out,0xd3a9c9,"");
            field(out,0xd3a89b,"");
            field(out,0xd3ee9b,"2bd304c7009604");
            field(out,0xd3ee9b,"d3012c07e5006400050003dbc104c9000503dac2");
            field(out,0xd3a99b,"");
            field(out,0xd3a9af,"");
        }
        field(out,0xd3a9a8,"");
        var font=new FontResource("monospace",IBM500,10,Map.of(65,6.,66,6.));
        var actual=read(preview(),out.toByteArray());
        assertEquals(2,actual.size());
        assertEquals(3,actual.getFirst().marks().size());
        assertEquals(read(new AfpPageReader(font),out.toByteArray()),actual);
    }

    @Test void tracesPhysicalControlStartsAcrossSplitFieldsAndNonPrintingNotes() throws IOException {
        var out=new ByteArrayOutputStream();
        field(out,0xd3a8a8,"");
        field(out,0xd3a8af,"");
        field(out,0xd3a8c9,"");
        field(out,0xd3a6af,"00000bb80bb80009f6000ce4000000");
        field(out,0xd3a9c9,"");
        field(out,0xd3a89b,"");
        int first=out.size();
        field(out,0xd3ee9b,"2bd304c7009604d3012c03f10503");
        field(out,0xd3eeee,"abcd");
        int second=out.size();
        field(out,0xd3ee9b,"dbc103dac2");
        field(out,0xd3a99b,"");
        int image=out.size();
        field(out,0xd3a8fb,"");
        field(out,0xd3eefb,"70009101ff94090002d002d000020001950203019601189b080001000000080808fe920006ff00000000ff93007100");
        field(out,0xd3a9fb,"");
        field(out,0xd3a9af,"");
        field(out,0xd3a9a8,"");
        var origins=new java.util.HashMap<Integer,PreviewReader.Source>();
        preview().read(new ByteArrayInputStream(out.toByteArray()),page->assertEquals(3,page.marks().size()),
                null,new PreviewReader.Options() {
                    @Override public java.util.function.BiConsumer<Integer,PreviewReader.Source> sources() {
                        return origins::put;
                    }
                });
        assertEquals(Map.of(0,new PreviewReader.Source(first,13,0xda,5,-1,"fallback"),
                1,new PreviewReader.Source(second,2,0xda,5,-1,"fallback"),
                2,new PreviewReader.Source(image)),origins);
    }

    @Test void indexesGroupedPagesWithoutCountingParserLookahead() throws IOException {
        var out=new ByteArrayOutputStream();
        field(out,0xd3a8a8,"");
        field(out,0xd3a8ad,"");
        for (int i=0;i<1001;i++) {
            field(out,0xd3a8af,"");
            field(out,0xd3a8c9,"");
            field(out,0xd3a6af,"00000bb80bb80009f6000ce4000000");
            field(out,0xd3a9c9,"");
            field(out,0xd3a9af,"");
        }
        field(out,0xd3a9ad,"");
        field(out,0xd3a9a8,"");
        var data=out.toByteArray();
        var index=PreviewIndex.read(new ByteArrayInputStream(data),new PreviewIndex.Fonts() {
            @Override public void register(String alias,byte[] font) { fail("Unexpected font"); }
            @Override public double measure(String alias,double size,String text) { return fail("Unexpected text"); }
        });
        assertEquals(1001,index.count());
        assertThrows(IndexOutOfBoundsException.class,()->index.page(-1));
        assertThrows(IndexOutOfBoundsException.class,()->index.page(1001));
        for (int i=1;i<index.count();i++) {
            var previous=index.page(i-1);
            assertEquals(previous.start()+previous.length(),index.page(i).start());
        }
        assertEquals(18,index.page(0).start());
        var last=index.page(1000);
        assertEquals(data.length-18,last.start()+last.length());
        var pages=new ArrayList<PageModel>();
        preview().read(new ByteArrayInputStream(data,last.start(),last.length()),pages::add,index);
        assertEquals(1,pages.size());
        assertEquals(612,pages.getFirst().width(),.001);
        assertThrows(IOException.class,()->preview().read(
                new ByteArrayInputStream(data,last.start(),last.length()+9),pages::add,index));
    }

    @Test void rejectsBadFramingNestingAndMissingGeometry() throws IOException {
        assertThrows(EOFException.class,()->read(preview(),new byte[]{0x5a}));
        var out=new ByteArrayOutputStream();
        field(out,0xd3a9af,"");
        assertThrows(IOException.class,()->read(preview(),out.toByteArray()));
        out.reset();
        for (int id:new int[]{0xd3a8a8,0xd3a8af,0xd3a9af,0xd3a9a8}) field(out,id,"");
        assertThrows(IOException.class,()->read(preview(),out.toByteArray()));
    }
}
