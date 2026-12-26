package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

/** Input checks run before decoding or allocating a glyph surface. */
final class GlyphInput {
    private GlyphInput() {}

    static void checkSize(int w,int h,DocumentBudget budget) throws IOException {
        if (w<1 || h<1 || w>4096 || h>4096 || (long)w*h>4_194_304)
            throw new IOException("Color glyph raster limit exceeded");
        budget.reserveRaster(w,h);
    }

    static byte[] validate(byte[] bytes) throws IOException {
        if (bytes.length>=2 && bytes[0]==31 && bytes[1]==(byte)139) {
            try (var in=new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                bytes=in.readNBytes(1_048_577);
            }
        }
        if (bytes.length>1_048_576) throw new IOException("SVG glyph too large");
        String source=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (source.indexOf(0)>=0) throw new IOException("Unexpected SVG character encoding");
        var factory=XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        try {
            var xml=factory.createXMLStreamReader(new java.io.StringReader(source));
            String encoding=xml.getCharacterEncodingScheme();
            if (encoding!=null && !encoding.equalsIgnoreCase("UTF-8")) throw new IOException("Expected UTF-8 SVG");
            int depth=0,nodes=0;
            while (xml.hasNext()) {
                switch (xml.next()) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        if (++depth>64 || ++nodes>4096) throw new IOException("SVG glyph complexity limit");
                        switch (xml.getLocalName()) {
                            case "svg","g","defs","path","rect","circle","ellipse","polygon","polyline","line",
                                 "linearGradient","radialGradient","stop","clipPath","title","desc","use" -> { }
                            default -> throw new IOException("Unsupported SVG glyph element");
                        }
                        for (int i=0;i<xml.getAttributeCount();i++) {
                            var key=xml.getAttributeLocalName(i);
                            var value=xml.getAttributeValue(i).strip();
                            if (key.startsWith("on") || key.equals("base") || key.equals("href") && !value.startsWith("#")
                                    || value.contains("\\") || value.contains("/*") || value.contains("@")
                                    || value.toLowerCase(java.util.Locale.ROOT).replaceAll("url\\(#[a-z0-9._:-]+\\)","").contains("url("))
                                throw new IOException("Unsafe SVG glyph attribute");
                        }
                    }
                    case XMLStreamConstants.END_ELEMENT -> depth--;
                    case XMLStreamConstants.PROCESSING_INSTRUCTION, XMLStreamConstants.DTD,
                         XMLStreamConstants.ENTITY_REFERENCE -> throw new IOException("Unsupported SVG glyph declaration");
                    default -> { }
                }
            }
            xml.close();
        } catch (XMLStreamException e) { throw new IOException("Malformed SVG glyph",e); }
        return bytes;
    }
}
