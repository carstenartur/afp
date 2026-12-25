package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

interface FocaFace {
    record Glyph(PageModel.Mark mask, double advance) {}
    Glyph resolve(int code, Double variableSpace) throws IOException;

    static Glyph lookup(FocaCodePageResource page, java.util.Map<String,Glyph> glyphs,
                        double spaceAdvance, int code, Double variableSpace) throws IOException {
        var control=page.control();
        var entry=page.entries().get(code);
        int flags=entry==null ? control.defaultFlags() : entry.usageFlags();
        if ((flags & ~0x60)!=0) throw new IOException("Invalid or unsupported FOCA character: "+code);
        if (code==control.spaceCode() && (control.useFlags()&8)!=0)
            return new Glyph(null,(flags&0x20)!=0 ? 0 : variableSpace==null ? spaceAdvance : variableSpace);
        if (flags==0x60) return new Glyph(null,0);
        String id=entry==null ? control.defaultGlyphId() : entry.glyphId();
        var glyph=glyphs.get(id);
        if (glyph==null) throw new IOException("Missing FOCA glyph: "+id);
        return new Glyph((flags&0x40)!=0 ? null : glyph.mask(),(flags&0x20)!=0 ? 0 : glyph.advance());
    }

}
