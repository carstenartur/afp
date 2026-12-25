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
}
