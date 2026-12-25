package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Strict subset of MCF-2: named coded font and local identifier triplets. */
public final class CodedFontMapping {
    private CodedFontMapping() {}
    public sealed interface Reference permits CodedFontReference, CharacterSetReference {}
    public record CodedFontReference(String name) implements Reference {}
    public record CharacterSetReference(String characterSet, String codePage, Integer section) implements Reference {}

    public static Map<Integer,String> read(byte[] body, Charset names) throws IOException {
        var result = new LinkedHashMap<Integer,String>();
        for (var entry : readReferences(body, names).entrySet()) {
            if (!(entry.getValue() instanceof CodedFontReference coded))
                throw new IOException("Character set and code page require typed font resolution");
            result.put(entry.getKey(), coded.name());
        }
        return Map.copyOf(result);
    }

    public static Map<Integer,Reference> readReferences(byte[] body, Charset names) throws IOException {
        var result = new LinkedHashMap<Integer,Reference>();
        int offset=0;
        while (offset<body.length) {
            if (body.length-offset<2) throw new IOException("Truncated mapping group");
            int length=(u(body,offset)<<8)|u(body,offset+1);
            if (length<2 || length>body.length-offset) throw new IOException("Invalid mapping group length");
            int end=offset+length;
            String name=null, characterSet=null, codePage=null;
            Integer section=null;
            int id=-1;
            for (int p=offset+2;p<end;) {
                int n=u(body,p);
                if (n<2 || n>end-p) throw new IOException("Invalid mapping triplet length");
                switch (u(body,p+1)) {
                    case 2 -> {
                        if (n!=12 || u(body,p+3)!=0) throw new IOException("Unsupported font name format");
                        String value=new String(body,p+4,8,names).stripTrailing();
                        if (value.isBlank()) throw new IOException("Empty font name");
                        switch (u(body,p+2)) {
                            case 0x84, 0x8e -> {
                                if (name!=null) throw new IOException("Duplicate coded font name");
                                name=value;
                            }
                            case 0x85 -> {
                                if (codePage!=null) throw new IOException("Duplicate code page");
                                codePage=value;
                            }
                            case 0x86 -> {
                                if (characterSet!=null) throw new IOException("Duplicate character set");
                                characterSet=value;
                            }
                            default -> throw new IOException("Unsupported font name type");
                        }
                    }
                    case 0x26 -> {
                        if (n!=4 || section!=null || u(body,p+2)!=0)
                            throw new IOException("Unsupported resource section triplet");
                        section=u(body,p+3);
                    }
                    case 0x24 -> {
                        if (n!=4 || u(body,p+2)!=5 || id!=-1) throw new IOException("Invalid local font triplet");
                        id=u(body,p+3);
                    }
                    default -> throw new IOException("Unsupported font mapping triplet");
                }
                p+=n;
            }
            Reference reference;
            if (name!=null && characterSet==null && codePage==null && section==null)
                reference=new CodedFontReference(name);
            else if (name==null && characterSet!=null && codePage!=null)
                reference=new CharacterSetReference(characterSet,codePage,section);
            else throw new IOException("Incomplete or mixed font mapping");
            if (id<1 || id>253 || result.putIfAbsent(id,reference)!=null)
                throw new IOException("Invalid or duplicate coded font mapping");
            offset=end;
        }
        if (result.isEmpty()) throw new IOException("Empty coded font mapping");
        return Map.copyOf(result);
    }
    private static int u(byte[] b,int p) { return Byte.toUnsignedInt(b[p]); }
}
