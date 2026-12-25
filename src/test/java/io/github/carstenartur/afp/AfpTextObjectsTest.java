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

class AfpTextObjectsTest {
    private static byte[] twoObjects(boolean omitPosition) throws IOException {
        var input = new ByteArrayInputStream(AfpFixtures.textPage(List.of(
                new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        var output = new ByteArrayOutputStream();
        StructuredField field;
        while ((field = StructuredField.read(input)) != null) {
            field.write(output);
            if (field.identifier()==0xd3a99b) {
                new StructuredField(0xd3a89b,0,0,new byte[0]).write(output);
                byte[] text = omitPosition
                        ? new byte[]{0x2b,(byte)0xd3,3,(byte)0xda,(byte)0xc2}
                        : new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,50,4,(byte)0xd3,0,100,3,(byte)0xda,(byte)0xc2};
                new StructuredField(0xd3ee9b,0,0,text).write(output);
                new StructuredField(0xd3a99b,0,0,new byte[0]).write(output);
            }
        }
        return output.toByteArray();
    }
    private static AfpPageReader reader() {
        return new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of()));
    }
    @Test void preservesObjectOrder() throws IOException {
        var pages = new ArrayList<PageModel>();
        reader().read(new ByteArrayInputStream(twoObjects(false)),pages::add);
        var marks = pages.getFirst().marks();
        assertEquals(2,marks.size());
        assertEquals("A",assertInstanceOf(PageModel.Text.class,marks.get(0)).value());
        var second = assertInstanceOf(PageModel.Text.class,marks.get(1));
        assertEquals("B",second.value());
        assertEquals(12.0,second.x(),1e-9);
        assertEquals(24.0,second.y(),1e-9);
    }
    @Test void doesNotInheritPositionFromPreviousObject() throws IOException {
        var input = new ByteArrayInputStream(twoObjects(true));
        assertThrows(IOException.class, () -> reader().read(input,page -> fail("Unexpected output")));
    }
}
