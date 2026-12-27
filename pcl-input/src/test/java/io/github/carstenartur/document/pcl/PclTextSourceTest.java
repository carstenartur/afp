package io.github.carstenartur.document.pcl;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.fo.FoTarget;
import io.github.carstenartur.document.svg.SvgTarget;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.xml.sax.InputSource;

class PclTextSourceTest {
    @Test void reflowRequiresConsent()throws Exception {
        var input=new PclTextSource("\033EA&B\r\n<C>\r\fD\f");
        var limits=DocumentJob.Limits.DEFAULT;
        assertThrows(IOException.class,()->DocumentJob.run(input,new FoTarget(new StringWriter()),limits));
        var out=new StringWriter();
        assertEquals(2,DocumentJob.run(input,new FoTarget(out,true),limits).pages());
        var xml=DocumentBuilderFactory.newNSInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(out.toString())));
        var flows=xml.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Format","flow");
        assertEquals(2,flows.getLength());
        assertEquals("A&B\n<C>",flows.item(0).getTextContent());
        assertEquals("D",flows.item(1).getTextContent());
        assertEquals(2,DocumentJob.run(input,new SvgTarget((n,s)->assertTrue(s.contains("<text"))),limits).pages());
    }
    @Test void rejectUnknownControlsAndOverprint() {
        for(String invalid:new String[]{"\033&l0O","\u0080","x".repeat(81),"a\rb"})
            assertThrows(IOException.class,()->DocumentJob.run(new PclTextSource(invalid),
                    new FoTarget(new StringWriter(),true),DocumentJob.Limits.DEFAULT));
        assertThrows(IllegalArgumentException.class,()->new PclTextSource(" ".repeat(4_000_001)));
    }
}
