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
        return validate(bytes,io.github.carstenartur.afp.model.DocumentLimits.DEFAULT.newBudget());
    }

    private static void checkCss(String value) throws IOException {
        if (value.contains("\\") || value.contains("/*") || value.contains("@")
                || value.toLowerCase(java.util.Locale.ROOT)
                    .replaceAll("url\\(\\s*['\"]?#[a-z0-9._:-]+['\"]?\\s*\\)","")
                    .matches("(?s).*url\\s*\\(.*"))
            throw new IOException("Unsafe SVG glyph style");
    }

    private static void checkImage(String value,DocumentBudget budget) throws IOException {
        String format=value.startsWith("data:image/png;base64,")?"PNG":
                value.startsWith("data:image/jpeg;base64,")?"JPEG":null;
        if (format==null) throw new IOException("Expected an embedded PNG or JPEG");
        try {
            var data=java.util.Base64.getDecoder().decode(value.substring(value.indexOf(',')+1).replaceAll("\\s",""));
            BitmapStrikes.decodeImage(data,format,budget);
        } catch (IllegalArgumentException ex) { throw new IOException("Invalid SVG glyph image",ex); }
    }

    static byte[] validate(byte[] bytes,DocumentBudget budget) throws IOException {
        return validate(bytes,budget,ignored->null);
    }

    private static final java.util.regex.Pattern COLOR=java.util.regex.Pattern.compile(
            "var\\(\\s*--color([0-9]{1,5})\\s*(?:,\\s*(#[0-9a-fA-F]{3,8}|[a-zA-Z]+|rgba?\\([0-9.,% ]+\\)))?\\s*\\)");

    static byte[] validate(byte[] bytes,DocumentBudget budget,java.util.function.IntFunction<Integer> palette)
            throws IOException {
        if (bytes.length>=2 && bytes[0]==31 && bytes[1]==(byte)139) {
            try (var in=new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                bytes=in.readNBytes(1_048_577);
            }
        }
        if (bytes.length>1_048_576) throw new IOException("SVG glyph too large");
        String source=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (source.indexOf(0)>=0) throw new IOException("Unexpected SVG character encoding");
        if (source.contains("var(")) {
            var variables=COLOR.matcher(source);
            var result=new StringBuilder();
            int references=0;
            while (variables.find()) {
                if (++references>4096) throw new IOException("Too many SVG color references");
                Integer value=palette.apply(Integer.parseInt(variables.group(1)));
                String fallback=variables.group(2)==null?"currentColor":variables.group(2);
                variables.appendReplacement(result,value==null?fallback:"rgba("+((value>>>16)&255)+","
                        +((value>>>8)&255)+","+(value&255)+","+(value>>>24)/255.0+")");
            }
            source=variables.appendTail(result).toString();
            bytes=source.getBytes(StandardCharsets.UTF_8);
            if (bytes.length>1_048_576) throw new IOException("Expanded SVG glyph too large");
        }
        var factory=XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        try {
            var xml=factory.createXMLStreamReader(new java.io.StringReader(source));
            String encoding=xml.getCharacterEncodingScheme();
            if (encoding!=null && !encoding.equalsIgnoreCase("UTF-8")) throw new IOException("Expected UTF-8 SVG");
            int depth=0,nodes=0;
            StringBuilder style=null;
            while (xml.hasNext()) {
                switch (xml.next()) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        if (++depth>64 || ++nodes>4096) throw new IOException("SVG glyph complexity limit");
                        String element=xml.getLocalName();
                        if (style!=null || depth==1 && !element.equals("svg")
                                || xml.getNamespaceURI()!=null && !"http://www.w3.org/2000/svg".equals(xml.getNamespaceURI()))
                            throw new IOException("Unexpected SVG element");
                        switch (element) {
                            case "style" -> style=new StringBuilder();
                            case "svg","g","defs","path","rect","circle","ellipse","polygon","polyline","line",
                                 "linearGradient","radialGradient","stop","clipPath","title","desc","use",
                                 "symbol","marker","mask","pattern","image","filter","feBlend","feColorMatrix",
                                 "feComponentTransfer","feFuncA","feFuncR","feFuncG","feFuncB","feComposite",
                                 "feConvolveMatrix","feDiffuseLighting","feDisplacementMap","feDistantLight",
                                 "feFlood","feGaussianBlur","feImage","feMerge","feMergeNode","feMorphology",
                                 "feOffset","fePointLight","feSpecularLighting","feSpotLight","feTile","feTurbulence" -> { }
                            default -> throw new IOException("Unsupported SVG glyph element");
                        }
                        for (int i=0;i<xml.getAttributeCount();i++) {
                            var key=xml.getAttributeLocalName(i);
                            var value=xml.getAttributeValue(i).strip();
                            if (key.startsWith("on") || key.equals("base"))
                                throw new IOException("Unsafe SVG glyph attribute");
                            if (key.equals("href") && !value.startsWith("#")) {
                                if (!element.equals("image") && !element.equals("feImage"))
                                    throw new IOException("External SVG glyph reference");
                                checkImage(value,budget);
                            } else checkCss(value);
                        }
                    }
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                        if (style!=null) style.append(xml.getText());
                    }
                    case XMLStreamConstants.END_ELEMENT -> {
                        if (style!=null) { checkCss(style.toString()); style=null; }
                        depth--;
                    }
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
