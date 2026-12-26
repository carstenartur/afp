package io.github.carstenartur.afp;

import java.awt.Font;
import java.io.*;
import java.nio.ByteBuffer;
import static io.github.carstenartur.afp.FontTriplets.*;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Embedded sfnt objects and collections with UTF-16BE names and Unicode TRN data. */
final class DataObjectFonts {
    record Member(Font font,VerticalMetrics metrics,List<String> links,String oid,boolean collection) {}
    private final Map<String,Member> fonts=new HashMap<>();
    private final DocumentBudget budget;
    private final FontLibrary library;
    private final OpenTypeLanguage language;
    private Reference resource;
    private String container;
    private ByteArrayOutputStream bytes;

    DataObjectFonts(DocumentBudget budget) { this(budget,FontLibrary.EMPTY); }
    DataObjectFonts(DocumentBudget budget,FontLibrary library) { this(budget,library,OpenTypeLanguage.DEFAULT); }
    DataObjectFonts(DocumentBudget budget,FontLibrary library,OpenTypeLanguage language) {
        this.budget=budget;
        this.library=library;
        this.language=language;
    }
    private Member resolve(String name) {
        var inline=fonts.get(FontLibrary.key(name));
        return inline==null ? library.find(name) : inline;
    }

    void begin(byte[] b) throws IOException {
        resource=parse(b,20,b.length,1);
        bytes=new ByteArrayOutputStream();
    }

    void field(StructuredField field) throws IOException {
        if (field.flags()!=0 || field.reserved()!=0) throw new IOException("Unsupported font object header");
        byte[] b=field.body();
        switch (field.identifier()) {
            case 0xd3a892 -> {
                container=ImageInclude.name(b);
                if (parse(b,8,b.length,0).collection()!=resource.collection())
                    throw new IOException("Font container classification mismatch");
            }
            case 0xd3ee92 -> {
                budget.reserveEncodedBytes(b.length);
                bytes.writeBytes(b);
            }
            case 0xd3a992 -> {
                if (!ImageInclude.name(b).equals(container)) throw new IOException("Mismatched font container");
                container=null;
            }
            default -> throw new IOException("Expected font container");
        }
    }

    void end() throws IOException {
        if (bytes.size()<12 || container!=null)
            throw new IOException("Invalid or duplicate font container");
        byte[] data=bytes.toByteArray();
        bytes=null;
        if ((ByteBuffer.wrap(data).getInt()==0x74746366)!=resource.collection())
            throw new IOException("Font classification and data disagree");
        var decoded=FontLibrary.decode(data);
        for (var entry:resource.links().entrySet()) {
            String name=entry.getKey();
            var source=resource.collection() ? decoded.find(name) : decoded.single();
            if (source==null) throw new UnresolvedFontException(name);
            var member=new Member(source.font(),source.metrics(),List.copyOf(entry.getValue()),source.oid(),source.collection());
            if (fonts.putIfAbsent(FontLibrary.key(name),member)!=null)
                throw new IOException("Duplicate font: "+name);
        }
        resource=null;
    }

    void map(byte[] body,Map<Integer,FocaFace> selected,Set<Integer> local) throws IOException {
        if (body.length==0) throw new IOException("Empty MDR");
        for (int p=0;p<body.length;) {
            if (body.length-p<2) throw new IOException("Truncated MDR");
            int n=u16(body,p);
            if (n<2 || n>body.length-p) throw new IOException("Invalid MDR length");
            var ref=parse(body,p+2,p+n,0xde);
            var font=resolve(ref.name());
            if (font==null) throw new UnresolvedFontException(ref.name());
            if (local.contains(ref.id()) || selected.containsKey(ref.id())) throw new IOException("Duplicate font ID");
            List<Member> chain=new ArrayList<>();
            chain.add(font);
            for (String link:font.links()) {
                var linked=resolve(link);
                if (linked==null) throw new UnresolvedFontException(link);
                chain.add(linked);
            }
            selected.put(ref.id(),new UnicodeFace(chain,ref.size()/20f,ref.rotation(),budget,language));
            p+=n;
        }
    }
}
