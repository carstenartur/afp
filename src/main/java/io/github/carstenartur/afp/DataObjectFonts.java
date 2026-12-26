package io.github.carstenartur.afp;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Embedded sfnt objects and collections with UTF-16BE names and Unicode TRN data. */
final class DataObjectFonts {
    private static final byte[] FONT_OID=HexFormat.of().parseHex("06072b120004010133");
    private static final byte[] COLLECTION_OID=HexFormat.of().parseHex("06072b120004010135");
    record Member(Font font,VerticalMetrics metrics,List<String> links) {}
    private final Map<String,Member> fonts=new HashMap<>();
    private final DocumentBudget budget;
    private Reference resource;
    private String container;
    private ByteArrayOutputStream bytes;

    DataObjectFonts(DocumentBudget budget) { this.budget=budget; }

    private static int u16(byte[] b,int offset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(b).getShort(offset));
    }

    private record Reference(String name,int id,int size,int rotation,boolean collection,Map<String,List<String>> links) {}

    // BRS, BOC and MDR share the same object classification.
    private static Reference parse(byte[] b,int start,int end,int kind) throws IOException {
        boolean classified=false,unicode=false,collection=false;
        Map<String,List<String>> links=new LinkedHashMap<>();
        String base=null;
        int rotation=0;
        String name=null;
        int id=-1,size=-1;
        for (int p=start;p<end;) {
            int n=Byte.toUnsignedInt(b[p]);
            if (n<2 || n>end-p) throw new IOException("Malformed object triplet");
            switch (Byte.toUnsignedInt(b[p+1])) {
                case 0x10 -> {
                    if (classified || n<24 || b[p+3]!=0x41) throw new IOException("Invalid font classification");
                    collection=Arrays.equals(b,p+8,p+17,COLLECTION_OID,0,9);
                    if (!collection &&
                            !Arrays.equals(b,p+8,p+17,FONT_OID,0,9))
                        throw new IOException("Unsupported font object class");
                    classified=true;
                }
                case 1 -> {
                    if (unicode || n!=6 || u16(b,p+2)!=0 || u16(b,p+4)!=1200)
                        throw new IOException("Expected Unicode font name");
                    unicode=true;
                }
                case 2 -> {
                    if (n<5 || b[p+3]!=0) throw new IOException("Invalid object name");
                    int type=Byte.toUnsignedInt(b[p+2]);
                    if (type==0xbe && kind==0xde && n==5 && id<0) id=Byte.toUnsignedInt(b[p+4]);
                    else if (unicode && (type==kind && name==null || kind==1 && (type==0x6e || type==0x7e))) {
                        String value=StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(b,p+4,n-4)).toString();
                        if (value.isBlank()) throw new IOException("Empty font name");
                        if (type==0x7e) {
                            if (base==null || links.get(base).contains(value) || value.equals(base))
                                throw new IOException("Invalid font link");
                            links.get(base).add(value);
                        } else {
                            if (type==kind) name=value;
                            if (kind==1) {
                                base=value;
                                if (links.putIfAbsent(base,new ArrayList<>())!=null)
                                    throw new IOException("Duplicate base font");
                            }
                        }
                    } else throw new IOException("Unexpected font identifier");
                }
                case 0x8b -> {
                    if (kind!=0xde || size!=-1 || n!=16 || u16(b,p+2)!=0x20 || u16(b,p+6)!=0
                            || u16(b,p+8)%0x2d00!=0 || u16(b,p+8)>0x8700 || u16(b,p+10)!=3 || u16(b,p+12)!=1 || u16(b,p+14)!=0)
                        throw new IOException("Unsupported data object font descriptor");
                    size=u16(b,p+4);
                    rotation=u16(b,p+8)/128;
                }
                default -> throw new IOException("Unexpected data object font triplet");
            }
            p+=n;
        }
        if (!classified || kind==0xde && (name==null || id<1 || id>253 || size<1 || size>32767))
            throw new IOException("Incomplete data object font reference");
        if (kind==1 && collection && name!=null) links.remove(name);
        if (kind==1 && (links.isEmpty() || !collection && (name==null || links.size()!=1)))
            throw new IOException("Invalid font base identifiers");
        return new Reference(name,id,size,rotation,collection,links);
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
        int tag=ByteBuffer.wrap(data).getInt();
        if (resource.collection()) {
            int count=ByteBuffer.wrap(data).getInt(8);
            if (tag!=0x74746366 || count<1 || count>256 || count>(data.length-12)/4
                    || resource.links().size()>count)
                throw new IOException("Invalid font collection");
        } else if (tag!=0x00010000 && tag!=0x4f54544f) throw new IOException("Expected TrueType or OpenType");
        try {
            var members=Font.createFonts(new ByteArrayInputStream(data));
            for (var entry:resource.links().entrySet()) {
                String name=entry.getKey();
                int index=0;
                if (resource.collection()) {
                    while (index<members.length && !name.equals(members[index].getFontName(Locale.ENGLISH))) index++;
                    if (index==members.length) throw new UnresolvedFontException(name);
                }
                var member=new Member(members[index],VerticalMetrics.read(data,index),List.copyOf(entry.getValue()));
                if (fonts.putIfAbsent(name,member)!=null) throw new IOException("Duplicate font: "+name);
            }
            resource=null;
        } catch (FontFormatException | IllegalArgumentException e) {
            throw new IOException("Invalid sfnt font",e);
        }
    }

    void map(byte[] body,Map<Integer,FocaFace> selected,Set<Integer> local) throws IOException {
        if (body.length==0) throw new IOException("Empty MDR");
        for (int p=0;p<body.length;) {
            if (body.length-p<2) throw new IOException("Truncated MDR");
            int n=u16(body,p);
            if (n<2 || n>body.length-p) throw new IOException("Invalid MDR length");
            var ref=parse(body,p+2,p+n,0xde);
            var font=fonts.get(ref.name());
            if (font==null) throw new UnresolvedFontException(ref.name());
            if (local.contains(ref.id()) || selected.containsKey(ref.id())) throw new IOException("Duplicate font ID");
            List<Member> chain=new ArrayList<>();
            chain.add(font);
            for (String link:font.links()) {
                var linked=fonts.get(link);
                if (linked==null) throw new UnresolvedFontException(link);
                chain.add(linked);
            }
            selected.put(ref.id(),new UnicodeFace(chain,ref.size()/20f,ref.rotation(),budget));
            p+=n;
        }
    }
}
