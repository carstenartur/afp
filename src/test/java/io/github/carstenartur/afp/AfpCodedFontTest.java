package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpCodedFontTest {
    @Test void resolvesNamedFontThroughPageMapping() throws IOException {
        var input=new ByteArrayInputStream(AfpFixtures.textPage(List.of(
                new AfpFixtures.Line(100,200,new byte[]{65}))));
        var out=new ByteArrayOutputStream();
        var charset=Charset.forName("IBM037");
        StructuredField field;
        while ((field=StructuredField.read(input))!=null) {
            if (field.identifier()==0xd3a9c9) {
                byte[] group={0,18,12,2,(byte)0x84,0,0,0,0,0,0,0,0,0,4,0x24,5,2};
                System.arraycopy("FONT0001".getBytes(charset),0,group,6,8);
                new StructuredField(0xd3ab8a,0,0,group).write(out);
            }
            if (field.identifier()==0xd3ee9b) field=new StructuredField(0xd3ee9b,0,0,
                    new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,100,4,(byte)0xd3,0,(byte)200,
                            3,(byte)0xf1,2,3,(byte)0xda,65});
            field.write(out);
        }
        var fallback=new FontResource("Serif",charset,12,Map.of());
        var named=new FontResource("Monospaced",Charset.forName("US-ASCII"),16,Map.of());
        var svg=new StringWriter();
        new AfpPageReader(fallback,Map.of(),Map.of("FONT0001",named))
                .read(new ByteArrayInputStream(out.toByteArray()),new SvgRenderer(svg));
        assertTrue(svg.toString().contains("font-family=\"Monospaced\""));
        assertTrue(svg.toString().contains(">A</text>"));
        assertThrows(IOException.class,()->new AfpPageReader(fallback).read(
                new ByteArrayInputStream(out.toByteArray()),page->fail("Unexpected output")));
    }
}
