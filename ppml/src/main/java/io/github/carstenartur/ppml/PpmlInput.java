// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.zip.*;
import javax.xml.stream.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.zip.ZipInputStream.*;

/** Bounded, read-only package. Nothing is extracted or fetched. */
record PpmlInput(Node root, Map<String,byte[]> files) {
    static final String NS = "urn://www.podi.org/ppml/ppml3";
    static final int XML = 8 << 20, FILE = 32 << 20, TOTAL = 64 << 20, COUNT = 2048;

    record Node(String name, Map<String,String> attrs, List<Node> children, String text, int line, int column) {
        IOException error(String section, String detail) {
            return new IOException("PPML 3.0 §" + section + " at " + line + ":" + column
                    + " <" + name + ">: " + detail);
        }
    }

    static PpmlInput read(InputStream input, Map<String,byte[]> supplied) throws IOException {
        var data = new PushbackInputStream(input, 2);
        byte[] signature = data.readNBytes(2);
        data.unread(signature);
        byte[] xml = null;
        int remaining = TOTAL;
        var files = new HashMap<String,byte[]>();
        var names = new Names();
        if (Arrays.equals(signature, new byte[]{'P','K'})) {
            byte[] archive = limited(data, TOTAL);
            var directory = new Directory(archive);
            try (var zip = new ZipInputStream(new ByteArrayInputStream(archive), UTF_8)) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                    String name = e.getName();
                    if (e.isDirectory()) name = name.substring(0,name.length()-1);
                    names.register(name,e.isDirectory());
                    boolean manifest = name.toLowerCase(Locale.ROOT).endsWith(".ppml");
                    byte[] bytes = limited(zip, e.isDirectory() ? 0 : Math.min(remaining, manifest ? XML : FILE));
                    directory.verify(e);
                    remaining -= bytes.length;
                    if (e.isDirectory()) continue;
                    if (manifest) {
                        if (xml != null || name.contains("/"))
                            throw new IOException("PPML Packaging §4.2: expected one top-level .ppml file");
                        xml = bytes;
                    } else files.put(name,bytes);
                }
            } catch (IllegalArgumentException ex) {
                throw new IOException("Invalid ZIP entry",ex);
            }
            if (xml == null || !directory.complete()) throw new IOException("Incomplete PPML package");
        } else {
            xml = limited(data, XML);
            remaining -= xml.length;
        }
        for (var entry : supplied.entrySet()) {
            names.register(entry.getKey(),false);
            byte[] bytes = entry.getValue();
            if (bytes.length > Math.min(remaining,FILE)) throw new IOException("Resource budget exceeded");
            remaining -= bytes.length;
            files.put(entry.getKey(), bytes.clone());
        }
        return new PpmlInput(parse(xml), Map.copyOf(files));
    }

    private static byte[] limited(InputStream in, int max) throws IOException {
        byte[] bytes = in.readNBytes(max+1);
        if (bytes.length > max) throw new IOException("PPML input exceeds byte budget");
        return bytes;
    }

    /** ZipInputStream reads only local headers. Match each completed entry against the
     * central directory without extracting files or trusting the advertised sizes. */
    private static final class Directory {
        private final ByteBuffer zip;
        private final int start;
        private final Map<String,Integer> headers=new HashMap<>();
        private int cursor;

        private int u16(int at) { return Short.toUnsignedInt(zip.getShort(at)); }
        Directory(byte[] archive) throws IOException {
            zip=ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN);
            int end=archive.length-ENDHDR;
            if (end<0 || zip.getInt(end)!=ENDSIG || u16(end+ENDCOM)!=0 || zip.getInt(end+4)!=0)
                throw new IOException("Expected a complete single-disk ZIP without archive comment");
            int count=u16(end+ENDTOT);
            start=zip.getInt(end+ENDOFF);
            if (count>COUNT || count!=u16(end+ENDSUB) || start<0 || start>end || zip.getInt(end+ENDSIZ)!=end-start)
                throw new IOException("Invalid ZIP directory size or count");
            int at=start;
            for (int i=0;i<count;i++) {
                if (at>end-CENHDR || zip.getInt(at)!=CENSIG || u16(at+CENDSK)!=0)
                    throw new IOException("Invalid ZIP directory header");
                int length=u16(at+CENNAM);
                int next=at+CENHDR+length+u16(at+CENEXT)+u16(at+CENCOM);
                if (length==0 || length>128 || next>end) throw new IOException("Invalid ZIP entry length");
                String name=new String(archive,at+CENHDR,length,UTF_8);
                if (headers.put(name,at)!=null) throw new IOException("Duplicate ZIP directory entry");
                at=next;
            }
            if (at!=end) throw new IOException("Unexpected ZIP directory contents");
        }

        void verify(ZipEntry e) throws IOException {
            Integer at=headers.remove(e.getName());
            if (at==null || cursor>start-LOCHDR || zip.getInt(cursor)!=LOCSIG || zip.getInt(at+CENOFF)!=cursor)
                throw new IOException("Mismatched ZIP entry name or offset");
            int method=e.getMethod(), flags=u16(at+CENFLG);
            // Permit UTF-8 filenames, and for deflate, compression hints and data descriptors.
            int allowed=method==ZipEntry.STORED ? 0x800 : 0x80e;
            int unixMode=zip.getInt(at+CENATX)>>>28;
            if ((method!=ZipEntry.STORED && method!=ZipEntry.DEFLATED) || method!=u16(at+CENHOW)
                    || (flags & ~allowed)!=0 || flags!=u16(cursor+LOCFLG)
                    || (u16(at+CENVEM)>>>8)==3 && unixMode!=0 && unixMode!=(e.isDirectory() ? 4 : 8))
                throw new IOException("Unsupported ZIP entry type or flags");
            if (e.getSize()!=zip.getInt(at+CENLEN) || e.getCompressedSize()!=zip.getInt(at+CENSIZ)
                    || e.getCrc()!=Integer.toUnsignedLong(zip.getInt(at+CENCRC))
                    || e.getSize()==0 && e.getCrc()!=0)
                throw new IOException("Mismatched ZIP entry size or CRC");
            cursor+=LOCHDR+u16(cursor+LOCNAM)+u16(cursor+LOCEXT)+(int)e.getCompressedSize();
            if ((flags & 8)!=0) {
                if (cursor<=start-4 && zip.getInt(cursor)==EXTSIG) cursor+=4;
                cursor+=EXTHDR-4;
            }
            if (cursor>start) throw new IOException("ZIP entry overlaps directory");
        }

        boolean complete() { return headers.isEmpty() && cursor==start; }
    }

    private static final class Names {
        private final Set<String> explicit=new HashSet<>();
        private final Map<String,String> components=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        void register(String name,boolean directory) throws IOException {
            if (!safe(name) || explicit.size()>=COUNT || !explicit.add(name))
                throw new IOException("PPML Packaging §4: unsafe, duplicate or excessive entry");
            // Even when a directory marker is absent, its spelling and type are fixed.
            for (int i=0;i<=name.length();i++) {
                if (i<name.length() && name.charAt(i)!='/') continue;
                String path=name.substring(0,i);
                String kind=i<name.length() || directory ? path+"/" : path;
                String previous=components.putIfAbsent(path,kind);
                if (previous!=null && !previous.equals(kind))
                    throw new IOException("PPML Packaging §4.4: conflicting directory or file name");
            }
        }
    }

    static boolean safe(String name) {
        if (name.length() > 127 || name.isEmpty()) return false;
        for (String part : name.split("/",-1))
            if (part.isEmpty() || part.length()>31 || part.startsWith(".") || part.endsWith(".") || part.endsWith(" ") ||
                    part.chars().anyMatch(c -> c < 32 || c > 126 || "\\:*?\"<>|".indexOf(c) >= 0)) return false;
        return true;
    }

    private static Node parse(byte[] xml) throws IOException {
        var f = XMLInputFactory.newDefaultFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        f.setProperty(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
        f.setXMLResolver((a,b,c,d) -> {throw new XMLStreamException("External access disabled");});
        try {
            var r = f.createXMLStreamReader(new ByteArrayInputStream(xml), UTF_8.name());
            if (r.getCharacterEncodingScheme() != null && !"UTF-8".equalsIgnoreCase(r.getCharacterEncodingScheme()))
                throw new IOException("Expected UTF-8 XML");
            Node root = null;
            while (r.hasNext()) {
                int event = r.next();
                if (event == XMLStreamConstants.DTD) throw new IOException("DTD disabled");
                if (event == XMLStreamConstants.START_ELEMENT) root = node(r,1,new int[]{100_000});
            }
            r.close();
            if (root == null) throw new IOException("Missing PPML root");
            return root;
        } catch (XMLStreamException ex) {
            var where = ex.getLocation();
            throw new IOException("Malformed PPML XML" + (where == null ? "" :
                    " at " + where.getLineNumber() + ":" + where.getColumnNumber()), ex);
        }
    }

    private static Node node(XMLStreamReader r, int depth, int[] left) throws IOException, XMLStreamException {
        if (depth > 32 || --left[0] < 0 || r.getAttributeCount() > 24)
            throw new IOException("PPML XML structure limit");
        if (!NS.equals(r.getNamespaceURI())) throw new IOException("PPML 3.0 §7: expected namespace " + NS);
        var loc = r.getLocation();
        int line = loc.getLineNumber(), col = loc.getColumnNumber();
        String name = r.getLocalName();
        var attrs = new HashMap<String,String>();
        for (int i=0;i<r.getAttributeCount();i++) {
            if (r.getAttributeNamespace(i) != null) {
                if (javax.xml.XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI.equals(r.getAttributeNamespace(i))
                        && "schemaLocation".equals(r.getAttributeLocalName(i))) continue;
                throw new IOException("Unsupported attribute namespace at line " + line);
            }
            if (r.getAttributeValue(i).length()>1024) throw new IOException("Excessive attribute length");
            attrs.put(r.getAttributeLocalName(i),r.getAttributeValue(i));
        }
        var children = new ArrayList<Node>();
        var data = new StringBuilder();
        while (r.hasNext()) {
            switch (r.next()) {
                case XMLStreamConstants.START_ELEMENT -> children.add(node(r,depth+1,left));
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE ->
                    data.append(r.getText());
                case XMLStreamConstants.DTD, XMLStreamConstants.ENTITY_REFERENCE ->
                    throw new IOException("DTD and entities disabled");
                case XMLStreamConstants.END_ELEMENT -> {
                    return new Node(name,Map.copyOf(attrs),List.copyOf(children),data.toString(),line,col);
                }
                default -> { /* comments and processing instructions carry no print content */ }
            }
        }
        throw new IOException("Unexpected end of XML");
    }
}
