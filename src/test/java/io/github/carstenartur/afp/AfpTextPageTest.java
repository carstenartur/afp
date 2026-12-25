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
        byte[] bytes = AfpFixtures.textPage(java.util.List.of(new AfpFixtures.Line(100,100,new byte[]{(byte)0xc1,(byte)0xc2}), new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1,(byte)0xc2})));
        var font = new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of());
        var output = new StringWriter();
        new AfpPageReader(font).read(new ByteArrayInputStream(bytes),new SvgRenderer(output));
        assertTrue(output.toString().contains("x=\"24.0\" y=\"24.0\""));
        assertTrue(output.toString().contains("x=\"24.0\" y=\"48.0\""));
        assertEquals(2,output.toString().split(">AB</text>",-1).length-1);
        assertThrows(IOException.class, () -> new AfpPageReader().read(
                new ByteArrayInputStream(bytes), page -> fail("Unexpected output")));
    }
}
