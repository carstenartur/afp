// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.*;
import java.math.BigDecimal;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Builds one self-contained job. Resource identifiers are local to this builder. */
public final class PpmlWriter {
    /** Object number returned by object(), followed by lower-left page coordinates in points. */
    public record Mark(int object, double x, double y) {
        public Mark { coordinate(x); coordinate(y); }
    }

    private static final Map<String,String> EXTENSIONS=Map.of("image/png","png","image/jpeg","jpg",
            "image/tiff","tif","application/pdf","pdf","application/postscript","ps",
            "application/vnd.ibm.modcap","afp");
    private record Key(String format,String digest,double width,double height) {}
    private record Resource(int number,String path,byte[] content) {}
    private final Map<Key,Resource> objects=new LinkedHashMap<>();
    private final BitSet used=new BitSet();
    private final StringBuilder pages=new StringBuilder();
    private int pageCount, bytes, elements=2;

    /** Supply trusted encoded bytes. The caller must verify the media and format before delivery. */
    public int object(String format, byte[] content, double width, double height) throws IOException {
        size(width,height);
        if (!EXTENSIONS.containsKey(format) || content.length==0 || content.length>PpmlInput.FILE)
            throw new IllegalArgumentException("Invalid object format or length");
        String hash;
        try { hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
        var key=new Key(format,hash,width,height);
        var previous=objects.get(key);
        if (previous!=null) {
            if (!Arrays.equals(previous.content(),content)) throw new IOException("Inconsistent object bytes");
            return previous.number();
        }
        int id=objects.size()+1;
        if (id>=PpmlInput.COUNT || bytes+content.length>PpmlInput.TOTAL || elements+6>100_000)
            throw new IOException("PPML object budget exceeded");
        objects.put(key,new Resource(id,"images/r"+id+"."+EXTENSIONS.get(format),content.clone()));
        bytes+=content.length;
        elements+=6;
        return id;
    }

    /** The first page always opens a document. Pass true on each later recipient boundary. */
    public void page(double width,double height,boolean newDocument,List<Mark> marks) throws IOException {
        size(width,height);
        boolean start=newDocument || pageCount==0;
        if (marks.size()>8192 || elements+3+2*marks.size()>100_000 || pages.length()>PpmlInput.XML)
            throw new IOException("PPML page or placement budget exceeded");
        for (var mark:marks)
            if (mark.object()<1 || mark.object()>objects.size()) throw new IllegalArgumentException("Unknown object");
        if (start) {
            if (pageCount!=0) pages.append("</DOCUMENT>\n");
            pages.append("<DOCUMENT>\n");
            elements++;
        }
        pages.append("<PAGE><PAGE_DESIGN TrimBox=\"0 0 ").append(pair(width,height)).append("\"/>");
        for (var mark:marks) {
            used.set(mark.object());
            pages.append("<MARK Position=\"").append(pair(mark.x(),mark.y()))
                    .append("\"><OCCURRENCE_REF Ref=\"r").append(mark.object()).append("\"/></MARK>");
        }
        pages.append("</PAGE>\n");
        pageCount++;
        elements+=2+2*marks.size();
    }

    /** The caller owns the destination and must discard any partial archive on failure. */
    public void write(OutputStream destination) throws IOException {
        if (pageCount==0 || used.cardinality()!=objects.size())
            throw new IOException("Expected pages and no unused resources");
        var xml=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<PPML xmlns=\"")
                .append(PpmlInput.NS).append("\" Version=\"3.0\">\n");
        for (var entry:objects.entrySet()) {
            var key=entry.getKey();
            var value=entry.getValue();
            xml.append("<REUSABLE_OBJECT><OBJECT Position=\"0 0\"><SOURCE Format=\"")
                    .append(key.format()).append("\" Dimensions=\"").append(pair(key.width(),key.height()))
                    .append("\"><EXTERNAL_DATA Src=\"").append(value.path())
                    .append("\"/></SOURCE></OBJECT><OCCURRENCE_LIST><OCCURRENCE Name=\"r")
                    .append(value.number()).append("\" Scope=\"PPML\"/></OCCURRENCE_LIST></REUSABLE_OBJECT>\n");
        }
        xml.append("<JOB>\n").append(pages).append("</DOCUMENT></JOB></PPML>\n");
        if (xml.length()>PpmlInput.XML || xml.length()+bytes>PpmlInput.TOTAL)
            throw new IOException("PPML manifest or archive limit");
        try (var zip=new ZipOutputStream(new Limited(destination),UTF_8)) {
            entry(zip,"job.ppml",xml.toString().getBytes(UTF_8));
            for (var r:objects.values()) entry(zip,r.path(),r.content());
        }
    }

    private static void entry(ZipOutputStream zip,String path,byte[] data) throws IOException {
        var entry=new ZipEntry(path);
        entry.setTimeLocal(java.time.LocalDateTime.of(2000,1,1,0,0));
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
    }
    private static void size(double w,double h) {
        if (!(w>0 && h>0)) throw new IllegalArgumentException("Expected positive size");
        coordinate(w); coordinate(h);
    }
    private static void coordinate(double x) {
        if (!(Math.abs(x)<=100_000) || x!=0 && Math.abs(x)<0.000001)
            throw new IllegalArgumentException("Unsupported PPML coordinate");
    }
    private static String pair(double a,double b) {
        return decimal(a)+" "+decimal(b);
    }
    private static String decimal(double x) { return BigDecimal.valueOf(x).stripTrailingZeros().toPlainString(); }

    private static final class Limited extends OutputStream {
        private final OutputStream dest;
        private int remaining=PpmlInput.TOTAL;
        Limited(OutputStream dest) { this.dest=dest; }
        @Override public void write(int value) throws IOException {
            if (remaining--<=0) throw new IOException("PPML ZIP limit");
            dest.write(value);
        }
        @Override public void write(byte[] b,int off,int len) throws IOException {
            if (len>remaining) throw new IOException("PPML ZIP limit");
            remaining-=len;
            dest.write(b,off,len);
        }
    }
}
