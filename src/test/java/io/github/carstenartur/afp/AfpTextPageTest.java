package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpTextPageTest {
    @Test void convertsTwoExplicitTextLines() throws IOException {
        var bytes = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a8,0xd3a8af,0xd3a8c9})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        new StructuredField(0xd3a6af,0,0,new byte[]{0,0,0x0b,(byte)0xb8,0x0b,(byte)0xb8,0,0x09,(byte)0xf6,0,0x0c,(byte)0xe4,0,0,0}).write(bytes);
        for (int id : new int[]{0xd3a9c9,0xd3a89b})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        for (int baseline : new int[]{100,200}) {
            new StructuredField(0xd3ee9b,0,0,new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,
                    4,(byte)0xd3,0,(byte)baseline,4,(byte)0xda,(byte)0xc1,(byte)0xc2}).write(bytes);
        }
        for (int id : new int[]{0xd3a99b,0xd3a9af,0xd3a9a8})
            new StructuredField(id,0,0,new byte[0]).write(bytes);
        var font = new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of());
        var output = new StringWriter();
        new AfpPageReader(font).read(new ByteArrayInputStream(bytes.toByteArray()),new SvgRenderer(output));
        assertTrue(output.toString().contains("x=\"24.0\" y=\"24.0\""));
        assertTrue(output.toString().contains("x=\"24.0\" y=\"48.0\""));
        assertEquals(2,output.toString().split(">AB</text>",-1).length-1);
        assertThrows(IOException.class, () -> new AfpPageReader().read(
                new ByteArrayInputStream(bytes.toByteArray()), page -> fail("Unexpected output")));
    }
}
