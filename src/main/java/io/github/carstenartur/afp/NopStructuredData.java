// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

/** Bounded scalar extraction. Paths use JSON Pointer escaping, preserving repeated names. */
final class NopStructuredData {
    private static String child(String parent, String key) throws IOException {
        String path = parent+"/"+key.replace("~","~0").replace("/","~1");
        if (path.length() > 1024) throw new IOException("NOP path limit");
        return path;
    }

    private static final class Element {
        final String path;
        final StringBuilder content = new StringBuilder();
        boolean nested;
        Element(String path) { this.path = path; }
    }

    static void xml(String input, NopProfile.Output out) throws IOException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD,"");
        factory.setXMLResolver((a,b,c,d) -> { throw new XMLStreamException("External data disabled"); });
        var stack = new ArrayDeque<Element>();
        try {
            var reader = factory.createXMLStreamReader(new StringReader(input));
            try {
                while (reader.hasNext()) {
                    switch (reader.next()) {
                        case XMLStreamConstants.DTD, XMLStreamConstants.ENTITY_REFERENCE ->
                            throw new IOException("Unsupported XML declaration or entity");
                        case XMLStreamConstants.START_ELEMENT -> {
                            if (stack.size() >= 32) throw new IOException("NOP XML depth limit");
                            if (!stack.isEmpty()) stack.peek().nested = true;
                            var path = child(stack.isEmpty() ? "" : stack.peek().path,reader.getName().toString());
                            stack.push(new Element(path));
                            for (int i=0;i<reader.getAttributeCount();i++)
                                out.add(child(path,"@"+reader.getAttributeName(i)),reader.getAttributeValue(i));
                        }
                        case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                            if (!stack.isEmpty()) stack.peek().content.append(reader.getText());
                        }
                        case XMLStreamConstants.END_ELEMENT -> {
                            var e = stack.pop();
                            String value = e.content.toString();
                            if (!e.nested || !value.isBlank()) out.add(e.path,value);
                        }
                        default -> { }
                    }
                }
            } finally { reader.close(); }
        } catch (XMLStreamException e) {
            throw new IOException("Invalid NOP XML");
        }
    }

    // JSON leaves are strings or their literal lexical representation. Never evaluate expressions.
    private static final Pattern LITERAL = Pattern.compile(
            "true|false|null|-?(?:0|[1-9][0-9]*+)(?:[.][0-9]++)?(?:[eE][+-]?[0-9]++)?");
    private final String s;
    private final NopProfile.Output out;
    private int i;

    private NopStructuredData(String s, NopProfile.Output out) { this.s=s; this.out=out; }

    static void json(String input, NopProfile.Output out) throws IOException {
        var parser = new NopStructuredData(input,out);
        parser.value("",0);
        parser.space();
        if (parser.i!=input.length()) throw invalid();
    }

    private static IOException invalid() { return new IOException("Invalid NOP JSON"); }
    private void space() { while (i<s.length() && " \t\r\n".indexOf(s.charAt(i))>=0) i++; }

    private boolean take(char ch) {
        space();
        if (i==s.length() || s.charAt(i)!=ch) return false;
        i++;
        return true;
    }

    private void value(String path, int depth) throws IOException {
        if (depth>32) throw new IOException("NOP JSON depth limit");
        boolean object = take('{');
        if (object || take('[')) {
            char end = object ? '}' : ']';
            if (take(end)) return;
            int index=0;
            do {
                String key = object ? string() : Integer.toString(index++);
                if (object && !take(':')) throw invalid();
                value(child(path,key),depth+1);
            } while (take(','));
            if (!take(end)) throw invalid();
        } else {
            if (depth==0) throw invalid();
            if (i<s.length() && s.charAt(i)=='"') out.add(path,string());
            else {
                var m=LITERAL.matcher(s).region(i,s.length());
                if (!m.lookingAt()) throw invalid();
                out.add(path,m.group());
                i=m.end();
            }
        }
    }

    private String string() throws IOException {
        if (!take('"')) throw invalid();
        var result = new StringBuilder();
        while (i<s.length()) {
            char c = s.charAt(i++);
            if (c=='"') {
                if (result.codePoints().anyMatch(x -> x>=0xd800 && x<=0xdfff)) throw invalid();
                return result.toString();
            }
            if (c<32) throw invalid();
            if (c=='\\') {
                if (i==s.length()) throw invalid();
                c=s.charAt(i++);
                if (c=='u') {
                    int n=0;
                    for (int j=0;j<4;j++) {
                        if (i==s.length() || s.charAt(i)>127) throw invalid();
                        int d=Character.digit(s.charAt(i++),16);
                        if (d<0) throw invalid();
                        n=n*16+d;
                    }
                    c=(char)n;
                } else {
                    int escape="\"\\/bfnrt".indexOf(c);
                    if (escape<0) throw invalid();
                    c="\"\\/\b\f\n\r\t".charAt(escape);
                }
            }
            result.append(c);
        }
        throw invalid();
    }
}
