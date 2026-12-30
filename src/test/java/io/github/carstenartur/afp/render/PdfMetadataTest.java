// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.render;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.pdf.PdfDocument;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class PdfMetadataTest {
    private static final String RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
    private static final String DC = "http://purl.org/dc/elements/1.1/";
    private static final String PDFA = "http://www.aiim.org/pdfa/ns/id/";

    private static byte[] render(boolean archive, String description) throws IOException {
        var out = new ByteArrayOutputStream();
        byte[] profile = archive ? ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData() : null;
        var pdf = description == null
                ? new PdfDocument(out, null, profile, new byte[16], 1 << 20)
                : new PdfDocument(out, null, profile, new byte[16], 1 << 20, description);
        PageRenderer.to(pdf).render(new PageModel(10, 10, List.of()));
        pdf.finish();
        return out.toByteArray();
    }

    private static Element xmp(byte[] pdf) throws Exception {
        String body = new String(pdf, StandardCharsets.ISO_8859_1);
        String marker = "/Type /Metadata /Subtype /XML /Length ";
        int start = body.indexOf(marker);
        assertTrue(start > 0);
        assertEquals(start, body.lastIndexOf(marker));
        int end = body.indexOf(" >>\nstream\n", start);
        int length = Integer.parseInt(body.substring(start + marker.length(), end));
        int offset = end + " >>\nstream\n".length();
        assertTrue(body.startsWith("\nendstream", offset + length));
        var factory = DocumentBuilderFactory.newNSInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(pdf, offset, length)).getDocumentElement();
    }

    @Test void noDescriptionByDefault() throws Exception {
        var ordinary = new String(render(false, null), StandardCharsets.ISO_8859_1);
        assertFalse(ordinary.contains("/Metadata"));
        assertEquals(0, xmp(render(true, null)).getElementsByTagNameNS(DC, "description").getLength());
    }

    @Test void oneEscapedAlternativeWithoutChangingArchiveMode() throws Exception {
        String value = "[\r\n{\"name\":\"Höhe 🖨 & <x/> ]]> </rdf:li>\"}]";
        for (boolean archive : new boolean[]{false, true}) {
            byte[] data = render(archive, value);
            var pdf = new String(data, StandardCharsets.ISO_8859_1);
            assertTrue(pdf.contains("/Metadata "));
            assertEquals(archive, pdf.contains("/OutputIntents"));
            var root = xmp(data);
            assertEquals(1, root.getElementsByTagNameNS(DC, "description").getLength());
            var alt = (Element) root.getElementsByTagNameNS(RDF, "Alt").item(0);
            var item = (Element) alt.getElementsByTagNameNS(RDF, "li").item(0);
            assertEquals("x-default", item.getAttributeNS(XMLConstants.XML_NS_URI, "lang"));
            assertEquals(value, item.getTextContent());
            assertEquals(0, root.getElementsByTagName("x").getLength());
            var id = (Element) root.getElementsByTagNameNS(RDF, "Description").item(0);
            assertEquals(archive ? "2" : "", id.getAttributeNS(PDFA, "part"));
            assertEquals(archive ? "B" : "", id.getAttributeNS(PDFA, "conformance"));
        }
    }

    @Test void invalidTextAndExcessiveDescriptionsFailBeforeOutput() {
        for (String invalid : List.of("\0", "\uFFFF", "\uFFFE", "\uD800", "\uDC00", "x".repeat(1_048_577))) {
            var out = new ByteArrayOutputStream();
            assertThrows(IllegalArgumentException.class,
                    () -> new PdfDocument(out, null, null, null, 1 << 20, invalid));
            assertEquals(0, out.size());
        }
    }
}
