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
