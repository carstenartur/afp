package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpFontMappingTest {
    @Test void resolvesLocalFontInDocument() throws IOException {
        var input = new ByteArrayInputStream(AfpFixtures.textPage(List.of(
                new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        var output = new ByteArrayOutputStream();
        StructuredField field;
        while ((field=StructuredField.read(input))!=null) {
            if (field.identifier()==0xd3ee9b) {
                field = new StructuredField(field.identifier(),0,0,new byte[]{0x2b,(byte)0xd3,
                        4,(byte)0xc7,0,100,4,(byte)0xd3,0,(byte)200,
                        3,(byte)0xf1,2,3,(byte)0xda,65});
            }
            field.write(output);
        }
        var first = new FontResource("Serif",Charset.forName("IBM037"),12,Map.of());
        var second = new FontResource("Monospaced",Charset.forName("US-ASCII"),16,Map.of());
        var pages = new ArrayList<PageModel>();
        new AfpPageReader(first,Map.of(2,second)).read(new ByteArrayInputStream(output.toByteArray()),pages::add);
        var text = assertInstanceOf(PageModel.Text.class,pages.getFirst().marks().getFirst());
        assertEquals("A",text.value());
        assertEquals("Monospaced",text.fontFamily());
        assertEquals(16.0,text.size());
        assertThrows(IOException.class,()->new AfpPageReader(first).read(
                new ByteArrayInputStream(output.toByteArray()),page->fail("Unexpected output")));
    }
}
