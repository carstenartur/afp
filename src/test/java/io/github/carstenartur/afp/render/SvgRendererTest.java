package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SvgRendererTest {
    @Test void writesParseableSvgAndEscapesText() throws Exception {
        var output = new StringWriter();
        var renderer = new SvgRenderer(output);
        var page = new PageModel(100, 200, List.of(
                new PageModel.Text(10, 20, "<A & B>", "Serif", 12, 0xff112233),
                new PageModel.Line(1, 2, 3, 4, 1, 0x80123456)));
        renderer.render(page);
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(output.toString())));
        assertEquals("http://www.w3.org/2000/svg", document.getDocumentElement().getNamespaceURI());
        assertEquals("<A & B>", document.getElementsByTagNameNS("*", "text").item(0).getTextContent());
        assertEquals(1, document.getElementsByTagNameNS("*", "line").getLength());
        assertThrows(IOException.class, () -> renderer.render(page));
    }
    @Test void preservesRgbFormattingAndSupplementaryCharacters() throws Exception {
        var output = new StringWriter();
        String value = "A" + Character.toString(0x1f600);
        new SvgRenderer(output).render(new PageModel(100, 200, List.of(
                new PageModel.Text(10, 20, value, "Serif", 12, 0x80000001),
                new PageModel.Line(1, 2, 3, 4, 1, 0xffabcdef))));
        assertTrue(output.toString().contains("fill=\"#000001\""));
        assertTrue(output.toString().contains("stroke=\"#abcdef\""));
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(output.toString())));
        assertEquals(value, document.getElementsByTagName("text").item(0).getTextContent());
    }

    @Test void rejectsInvalidXmlCodePoints() {
        for (String value : List.of("\u0000", "\ud800", "\udc00", "\uffff")) {
            var page = new PageModel(100, 200, List.of(
                    new PageModel.Text(10, 20, value, "Serif", 12, 0xff000000)));
            assertThrows(IOException.class, () -> new SvgRenderer(new StringWriter()).render(page));
        }
    }
}
