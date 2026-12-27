package io.github.carstenartur.afp;

import java.io.*;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Print-file scope. Resolve pairs on first MCF use, independently of resource order. */
final class InlineFonts {
    private final DocumentBudget budget;
    private final Map<String,byte[]> sets=new HashMap<>();
    private final Map<String,FocaRasterFont.NamedPage> pages=new HashMap<>();
    private final Map<String,Map<Integer,String>> aliases=new HashMap<>();
    private final Map<String,FocaFace> cache=new HashMap<>();
    private ByteArrayOutputStream data;
    private String name,inner;
    private int begin;
    interface Outline {
        FocaFace read(InputStream input,FocaCodePageResource page,DocumentBudget budget,int height) throws IOException;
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
        if (field.identifier()==0xd3eeee) return;
        if (field.flags()!=0) throw new IOException("Unsupported font header");
        if (data.size()==0 && field.identifier()!=begin) throw new IOException("Font resource type mismatch");
        if (field.identifier()==begin) {
            if (b.length==31 && b[8]==17 && b[9]==0x62 && b[25]==6 && b[26]==0x63)
                b=Arrays.copyOf(b,8);
            if (b.length!=8 || data.size()!=0) throw new IOException("Invalid font header");
            inner=FocaRasterFont.name(b,0);
        } else if (field.identifier()==begin+0x100 && (b.length!=8 || !inner.equals(FocaRasterFont.name(b,0))))
            throw new IOException("Mismatched font name");
        // Resource-local sequence numbers do not affect the nested FOCA stream.
        field=new StructuredField(field.identifier(),0,0,b);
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
            if (b.length==0 || b.length%25!=0 || b.length>190*25) throw new IOException("Invalid coded font index");
            var sections=new LinkedHashMap<Integer,String>();
            int previous=-1;
            for (int p=0;p<b.length;p+=25) {
                for (int i=16;i<24;i++) if (b[p+i]!=0) throw new IOException("Unsupported coded font scaling");
                int section=b[p+24]&255;
                if (section<=previous || section==0 && b.length!=25 || section!=0 && (section<65 || section>254))
                    throw new IOException("Invalid coded font section");
                sections.put(section,FocaRasterFont.name(b,p)+"/"+FocaRasterFont.name(b,p+8));
                previous=section;
            }
            if (aliases.putIfAbsent(name,sections)!=null) throw new IOException("Duplicate coded font");
        } else if (begin==0xd3a887) {
            var cp=FocaRasterFont.page(new Bytes(bytes));
            if (pages.putIfAbsent(name,cp)!=null) throw new IOException("Duplicate code page");
        } else if (sets.putIfAbsent(name,bytes)!=null) throw new IOException("Duplicate font resource");
    }

    FocaFace resolve(String key) throws IOException {
        return resolve(key,0);
    }

    FocaFace resolve(String key,int height) throws IOException {
        if (height!=0) return pair(key,true,height);
        var sections=aliases.get(key);
        if (sections==null) return pair(key,false);
        if (sections.containsKey(0)) return pair(sections.get(0),true);
        var faces=new HashMap<Integer,FocaFace>();
        for (var entry:sections.entrySet()) {
            var face=pair(entry.getValue(),true);
            if (!(face instanceof FocaRasterFont)) throw new IOException("Expected sectioned raster font");
            faces.put(entry.getKey(),face);
        }
        return new Sections(faces);
    }

    private record Sections(Map<Integer,FocaFace> faces) implements FocaFace {
        @Override public FocaFace atRotation(int angle) throws IOException {
            var rotated=new HashMap<Integer,FocaFace>();
            for (var e:faces.entrySet()) rotated.put(e.getKey(),e.getValue().atRotation(angle));
            return new Sections(rotated);
        }

        @Override public boolean doubleByte() { return true; }

        @Override public String unicode(int code) {
            var face=faces.get(code>>>8);
            return face==null?"":face.unicode(face.doubleByte()?code:code&255);
        }

        @Override public int[] codes(byte[] data) throws IOException {
            return FocaCodePageResource.decode(data,2);
        }

        @Override public Glyph resolve(int code,Double space) throws IOException {
            var face=faces.get(code>>>8);
            if (face==null) throw new IOException("Unknown FOCA section");
            return face.resolve(face.doubleByte()?code:code&255,space);
        }
    }

    private FocaFace pair(String pair,boolean required) throws IOException {
        return pair(pair,required,0);
    }

    private FocaFace pair(String pair,boolean required,int height) throws IOException {
        String cacheKey=pair+"@"+height;
        int slash=pair.indexOf('/');
        if (slash<0) return null;
        if (cache.containsKey(cacheKey)) return cache.get(cacheKey);
        String set=pair.substring(0,slash), page=pair.substring(slash+1);
        byte[] font=sets.get(set);
        var cp=pages.get(page);
        if (font==null && cp==null && !required) return null;
        if (font==null || cp==null) throw new UnresolvedFontException(pair);
        var input=new Bytes(font);
        StructuredField.read(input);
        StructuredField.read(input);
        byte[] control=StructuredField.read(input).body();
        FocaFace face;
        if (control.length>1 && control[1]==0x1f)
            face=outline.read(new Bytes(font),cp.resource(),budget,height);
        else if (height!=0) throw new IOException("Cannot scale raster font");
        else face=FocaRasterFont.read(new Bytes(font),cp,budget);
        cache.put(cacheKey,face);
        return face;
    }
}
