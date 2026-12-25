package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Strict subset of MCF-2: named coded font and local identifier triplets. */
public final class CodedFontMapping {
    private CodedFontMapping() {}
    public static Map<Integer,String> read(byte[] body, Charset names) throws IOException {
        var result = new LinkedHashMap<Integer,String>();
        int offset=0;
        while (offset<body.length) {
            if (body.length-offset<2) throw new IOException("Truncated mapping group");
            int length=(u(body,offset)<<8)|u(body,offset+1);
            if (length<2 || length>body.length-offset) throw new IOException("Invalid mapping group length");
            int end=offset+length;
            String name=null;
            int id=-1;
            for (int p=offset+2;p<end;) {
                int n=u(body,p);
                if (n<2 || n>end-p) throw new IOException("Invalid mapping triplet length");
                switch (u(body,p+1)) {
                    case 2 -> {
                        if (n!=12 || (u(body,p+2)!=0x84 && u(body,p+2)!=0x8e) || u(body,p+3)!=0 || name!=null)
                            throw new IOException("Unsupported coded font name");
                        name=new String(body,p+4,8,names).stripTrailing();
                    }
                    case 0x24 -> {
                        if (n!=4 || u(body,p+2)!=5 || id!=-1) throw new IOException("Invalid local font triplet");
                        id=u(body,p+3);
                    }
                    default -> throw new IOException("Unsupported font mapping triplet");
                }
                p+=n;
            }
            if (name==null || name.isBlank() || id<1 || id>253 || result.putIfAbsent(id,name)!=null)
                throw new IOException("Invalid or duplicate coded font mapping");
            offset=end;
        }
        if (result.isEmpty()) throw new IOException("Empty coded font mapping");
        return Map.copyOf(result);
    }
    private static int u(byte[] b,int p) { return Byte.toUnsignedInt(b[p]); }
}
