package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Shared BRS, BOC and MDR classification independent of the font engine. */
final class FontTriplets {
    private FontTriplets() {}
    private static final byte[] FONT_OID={6,7,43,18,0,4,1,1,51};
    private static final byte[] COLLECTION_OID={6,7,43,18,0,4,1,1,53};
    static int u16(byte[] b,int offset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(b).getShort(offset));
    }

    record Reference(String name,int id,int size,int rotation,boolean collection,Map<String,List<String>> links) {}

    // BRS, BOC and MDR share the same object classification.
    static Reference parse(byte[] b,int start,int end,int kind) throws IOException {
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
                    collection=Arrays.equals(Arrays.copyOfRange(b,p+8,p+17),COLLECTION_OID);
                    if (!collection &&
                            !Arrays.equals(Arrays.copyOfRange(b,p+8,p+17),FONT_OID))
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
                case 0x50 -> {
                    if (kind!=0xde || n!=6 || u16(b,p+2)!=0x7200 || u16(b,p+4)!=0x7200)
                        throw new IOException("Unsupported font encoding");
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

}
