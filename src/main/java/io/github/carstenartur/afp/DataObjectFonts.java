package io.github.carstenartur.afp;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.FontRenderContext;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Single sfnt objects with UTF-16BE names and Unicode TRN data. */
final class DataObjectFonts {
    private static final byte[] FONT_OID=HexFormat.of().parseHex("06072b120004010133");
    private final Map<String,Font> fonts=new HashMap<>();
    private final DocumentBudget budget;
    private String name,container;
    private ByteArrayOutputStream bytes;

    DataObjectFonts(DocumentBudget budget) { this.budget=budget; }

    private static int u16(byte[] b,int offset) {
        return Short.toUnsignedInt(ByteBuffer.wrap(b).getShort(offset));
    }

    private record Reference(String name,int id,int size) {}

    // BRS, BOC and MDR share the same object classification.
    private static Reference parse(byte[] b,int start,int end,int kind) throws IOException {
        boolean classified=false,unicode=false;
        String name=null;
        int id=-1,size=-1;
        for (int p=start;p<end;) {
            int n=Byte.toUnsignedInt(b[p]);
            if (n<2 || n>end-p) throw new IOException("Malformed object triplet");
            switch (Byte.toUnsignedInt(b[p+1])) {
                case 0x10 -> {
                    if (classified || n<24 || b[p+3]!=0x41 ||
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
                    else if (type==kind && unicode && name==null) {
                        name=StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(b,p+4,n-4)).toString();
                        if (name.isBlank()) throw new IOException("Empty font name");
                    } else throw new IOException("Unexpected font identifier");
                }
                case 0x8b -> {
                    if (kind!=0xde || size!=-1 || n!=16 || u16(b,p+2)!=0x20 || u16(b,p+6)!=0
                            || u16(b,p+8)!=0 || u16(b,p+10)!=3 || u16(b,p+12)!=1 || u16(b,p+14)!=0)
                        throw new IOException("Unsupported data object font descriptor");
                    size=u16(b,p+4);
                }
                default -> throw new IOException("Unexpected data object font triplet");
            }
            p+=n;
        }
        if (!classified || kind!=0 && name==null || kind==0xde && (id<1 || id>253 || size<1 || size>32767))
            throw new IOException("Incomplete data object font reference");
        return new Reference(name,id,size);
    }

    void begin(byte[] b) throws IOException {
        name=parse(b,20,b.length,1).name();
        bytes=new ByteArrayOutputStream();
    }

    void field(StructuredField field) throws IOException {
        if (field.flags()!=0 || field.reserved()!=0) throw new IOException("Unsupported font object header");
        byte[] b=field.body();
        switch (field.identifier()) {
            case 0xd3a892 -> {
                container=ImageInclude.name(b);
                parse(b,8,b.length,0);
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
        if (bytes.size()<12 || container!=null || fonts.containsKey(name))
            throw new IOException("Invalid or duplicate font container");
        byte[] data=bytes.toByteArray();
        bytes=null;
        int tag=ByteBuffer.wrap(data).getInt();
        if (tag!=0x00010000 && tag!=0x4f54544f) throw new IOException("Expected TrueType or OpenType");
        try {
            fonts.put(name,Font.createFont(Font.TRUETYPE_FONT,new ByteArrayInputStream(data)));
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
            selected.put(ref.id(),new Face(font.deriveFont(ref.size()/20f),budget));
            p+=n;
        }
    }

    private static final class Face implements FocaFace {
        private static final FontRenderContext CONTEXT=new FontRenderContext(null,true,true);
        private final Font font;
        private final DocumentBudget budget;
        private final Map<Integer,Glyph> cache=new HashMap<>();
        Face(Font font,DocumentBudget budget) { this.font=font; this.budget=budget; }
        @Override public int[] codes(byte[] data) throws IOException {
            return StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(data)).codePoints().toArray();
        }
        @Override public Glyph resolve(int code,Double variableSpace) throws IOException {
            if (code==32 && variableSpace!=null) return new Glyph(null,variableSpace);
            if (cache.containsKey(code)) return cache.get(code);
            if (!font.canDisplay(code)) throw new IOException("Missing Unicode glyph: "+code);
            var vector=font.createGlyphVector(CONTEXT,Character.toChars(code));
            var path=GlyphOutline.path(vector.getOutline().getPathIterator(null),budget);
            var glyph=new Glyph(path,vector.getGlyphPosition(vector.getNumGlyphs()).getX());
            cache.put(code,glyph);
            return glyph;
        }
    }
}
