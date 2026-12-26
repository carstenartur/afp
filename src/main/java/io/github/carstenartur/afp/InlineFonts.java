package io.github.carstenartur.afp;

import java.io.*;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Print-file scope. Resolve pairs on first MCF use, independently of resource order. */
final class InlineFonts {
    private final DocumentBudget budget;
    private final Map<String,byte[]> sets=new HashMap<>();
    private final Map<String,FocaRasterFont.NamedPage> pages=new HashMap<>();
    private final Map<String,String> aliases=new HashMap<>();
    private final Map<String,FocaFace> cache=new HashMap<>();
    private ByteArrayOutputStream data;
    private String name;
    private int begin;
    interface Outline {
        FocaFace read(InputStream input,FocaCodePageResource page,DocumentBudget budget) throws IOException;
    }
    private final Outline outline;
    InlineFonts(DocumentBudget budget,Outline outline) { this.budget=budget; this.outline=outline; }

    // TeaVM's ByteArrayInputStream does not supply readNBytes on all targets.
    private static final class Bytes extends ByteArrayInputStream {
        Bytes(byte[] data) { super(data); }
        @Override public byte[] readNBytes(int n) {
            byte[] result=new byte[Math.min(n,available())];
            read(result,0,result.length);
            return result;
        }
    }

    void begin(int type,String resource) throws IOException {
        begin=switch(type) {
            case 0x40 -> 0xd3a889;
            case 0x41 -> 0xd3a887;
            case 0x42 -> 0xd3a88a;
            default -> throw new IOException("Unsupported resource type");
        };
        name=resource;
        data=new ByteArrayOutputStream();
    }

    void append(StructuredField field) throws IOException {
        byte[] b=field.body();
        if (field.reserved()!=0 || field.flags()!=0) throw new IOException("Unsupported font header");
        if (data.size()==0 && field.identifier()!=begin) throw new IOException("Font resource type mismatch");
        if (field.identifier()==begin || field.identifier()==begin+0x100) {
            if (b.length!=8 || !name.equals(FocaRasterFont.name(b,0))) throw new IOException("Mismatched font name");
        }
        budget.reserveEncodedBytes(b.length+9);
        field.write(data);
    }

    void end() throws IOException {
        byte[] bytes=data.toByteArray();
        data=null;
        if (begin==0xd3a88a) {
            var in=new Bytes(bytes);
            StructuredField.read(in);
            if (!Arrays.equals(StructuredField.read(in).body(),new byte[]{25,1}))
                throw new IOException("Unsupported coded font control");
            byte[] b=StructuredField.read(in).body();
            if (b.length!=25) throw new IOException("Unsupported coded font index");
            for (int i=16;i<25;i++) if (b[i]!=0) throw new IOException("Unsupported scaling or section");
            String pair=FocaRasterFont.name(b,0)+"/"+FocaRasterFont.name(b,8);
            if (aliases.putIfAbsent(name,pair)!=null) throw new IOException("Duplicate coded font");
        } else if (begin==0xd3a887) {
            var cp=FocaRasterFont.page(new Bytes(bytes));
            if (pages.putIfAbsent(name,cp)!=null) throw new IOException("Duplicate code page");
        } else if (sets.putIfAbsent(name,bytes)!=null) throw new IOException("Duplicate font resource");
    }

    FocaFace resolve(String key) throws IOException {
        String pair=aliases.getOrDefault(key,key);
        int slash=pair.indexOf('/');
        if (slash<0) return null;
        if (cache.containsKey(pair)) return cache.get(pair);
        String set=pair.substring(0,slash), page=pair.substring(slash+1);
        byte[] font=sets.get(set);
        var cp=pages.get(page);
        if (font==null && cp==null && !aliases.containsKey(key)) return null;
        if (font==null || cp==null) throw new UnresolvedFontException(pair);
        var input=new Bytes(font);
        StructuredField.read(input);
        StructuredField.read(input);
        byte[] control=StructuredField.read(input).body();
        FocaFace face;
        if (control.length>1 && control[1]==0x1f)
            face=outline.read(new Bytes(font),cp.resource(),budget);
        else face=FocaRasterFont.read(new Bytes(font),cp,budget);
        cache.put(pair,face);
        return face;
    }
}
