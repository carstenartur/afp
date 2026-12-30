package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

interface FocaFace {
    /** Intrinsic layers carry their own color. Layer 0 is the mask, 1..n are overlays. */
    record Glyph(PageModel.Mark mask, double advance, java.util.List<PageModel.Mark> overlays,
                 java.util.Set<Integer> intrinsic) {
        Glyph(PageModel.Mark mask,double advance) { this(mask,advance,java.util.List.of(),java.util.Set.of()); }
        public Glyph {
            overlays=java.util.List.copyOf(overlays);
            intrinsic=java.util.Set.copyOf(intrinsic);
        }
    }
    default String unicode(int code) { return ""; }
    default boolean doubleByte() { return false; }
    default int[] codes(byte[] data) throws IOException {
        int[] values=new int[data.length];
        for (int i=0;i<data.length;i++) values[i]=Byte.toUnsignedInt(data[i]);
        return values;
    }
    Glyph resolve(int code, Double variableSpace) throws IOException;

    default FocaFace atRotation(int degrees) throws IOException {
        if (degrees!=0) throw new IOException("Missing font rotation: "+degrees);
        return this;
    }

    static Glyph lookup(FocaCodePageResource page, java.util.Map<String,Glyph> glyphs,
                        double spaceAdvance, int code, Double variableSpace) throws IOException {
        var control=page.control();
        var entry=page.entries().get(code);
        int flags=entry==null ? control.defaultFlags() : entry.usageFlags();
        if ((flags & ~0x60)!=0) throw new IOException("Invalid or unsupported FOCA character: "+code);
        int space=control.spaceCode()+(control.codeWidth()==2?control.spaceSection()<<8:0);
        if (code==space && (control.useFlags()&8)!=0)
            return new Glyph(null,(flags&0x20)!=0 ? 0 : variableSpace==null ? spaceAdvance : variableSpace);
        if (flags==0x60) return new Glyph(null,0);
        String id=entry==null ? control.defaultGlyphId() : entry.glyphId();
        var glyph=glyphs.get(id);
        if (glyph==null) throw new IOException("Missing FOCA glyph: "+id);
        return new Glyph((flags&0x40)!=0 ? null : glyph.mask(),(flags&0x20)!=0 ? 0 : glyph.advance());
    }

}
