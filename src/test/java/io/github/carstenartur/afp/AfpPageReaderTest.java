package io.github.carstenartur.afp;

import java.io.*;
import org.junit.jupiter.api.Test;
import io.github.carstenartur.afp.render.DocumentReaders;
import io.github.carstenartur.afp.render.SvgRenderer;
import static org.junit.jupiter.api.Assertions.*;

class AfpPageReaderTest {
    private static byte[] fixture(boolean unsupported) throws IOException {
        var out = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a8,0xd3a8af,0xd3a8c9})
            new StructuredField(id,0,0,new byte[0]).write(out);
        new StructuredField(0xd3a6af,0,0,new byte[]{0,0,0x0b,(byte)0xb8,0x0b,(byte)0xb8,0,0x09,(byte)0xf6,0,0x0c,(byte)0xe4,0,0,0}).write(out);
        new StructuredField(0xd3a9c9,0,0,new byte[0]).write(out);
        if (unsupported) new StructuredField(0xd3ee9b,0,0,new byte[0]).write(out);
        for (int id : new int[]{0xd3a9af,0xd3a9a8})
            new StructuredField(id,0,0,new byte[0]).write(out);
        return out.toByteArray();
    }
    @Test void convertsGeometryToSvg() throws IOException {
        var output = new StringWriter();
        DocumentReaders.forFormat("afp").read(new ByteArrayInputStream(fixture(false)),new SvgRenderer(output));
        assertTrue(output.toString().contains("width=\"612.0pt\" height=\"792.0pt\""));
    }
    @Test void rejectsUnsupportedContentRatherThanRenderingBlank() throws IOException {
        assertThrows(IOException.class, () -> new AfpPageReader().read(new ByteArrayInputStream(fixture(true)), page -> fail("Unexpected page")));
    }
}
