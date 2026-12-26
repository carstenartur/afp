package io.github.carstenartur.afp;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.AttributedString;
import java.text.Bidi;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.DocumentBudget;

/** Page-local Unicode mapping with explicitly ordered physical fonts. */
final class UnicodeFace implements FocaFace {
    private static final FontRenderContext CONTEXT=new FontRenderContext(null,true,true);
    private final DocumentBudget budget;
    private final List<DataObjectFonts.Member> chain;
    private final int angle;
    private final Map<Integer,Glyph> cache=new HashMap<>();

    UnicodeFace(List<DataObjectFonts.Member> members,float size,int angle,DocumentBudget budget) {
        this.chain=members.stream().map(m->new DataObjectFonts.Member(
                m.font().deriveFont(size),m.metrics(),m.links())).toList();
        this.angle=angle;
        this.budget=budget;
    }

    private DataObjectFonts.Member select(int code) throws IOException {
        for (var member:chain) if (member.font().canDisplay(code)) return member;
        throw new IOException("Missing Unicode glyph: "+code);
    }

    private static String decode(byte[] data) throws IOException {
        return StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(data)).toString();
    }

    @Override public int[] codes(byte[] data) throws IOException { return decode(data).codePoints().toArray(); }

    @Override public Glyph resolve(int code,Double variableSpace) throws IOException {
        if (code==32 && variableSpace!=null) return new Glyph(null,variableSpace);
        if (cache.containsKey(code)) return cache.get(code);
        var member=select(code);
        var font=member.font();
        var vector=font.createGlyphVector(CONTEXT,Character.toChars(code));
        if (angle==90 || angle==270) {
            int id=member.metrics().verticalGlyph(vector.getGlyphCode(0));
            vector=font.createGlyphVector(CONTEXT,new int[]{id});
        }
        var outline=vector.getOutline();
        double width=vector.getGlyphPosition(vector.getNumGlyphs()).getX();
        double advance=width;
        var transform=new AffineTransform();
        if (angle==90 || angle==270) {
            var placement=member.metrics().placement(vector.getGlyphCode(0),font.getSize2D(),
                    outline.getBounds2D().getMinY());
            advance=placement.advance();
            if (angle==90) transform.translate(advance,0);
            transform.quadrantRotate(angle/90);
            transform.translate(-width/2,placement.originY());
        } else if (angle==180) {
            transform.translate(width,0);
            transform.quadrantRotate(2);
        }
        var glyph=new Glyph(GlyphOutline.path(outline.getPathIterator(transform),budget),advance);
        cache.put(code,glyph);
        return glyph;
    }

    record Run(Glyph glyph,boolean rtl) {}

    Run shape(byte[] data,int flags,int bidi,Boolean previous) throws IOException {
        if (angle!=0) throw new IOException("Complex text requires horizontal font metrics");
        String text=decode(data);
        if ((flags&0x80)==0) text=Normalizer.normalize(text,Normalizer.Form.NFC);
        boolean rtl=switch (bidi) {
            case 2,0x12 -> bidi==0x12 && previous!=null ? previous
                    : !new Bidi(text,Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight();
            case 4 -> false;
            case 5 -> true;
            default -> throw new IOException("Unsupported UCT paragraph direction");
        };
        var attributed=new AttributedString(text);
        attributed.addAttribute(TextAttribute.RUN_DIRECTION,rtl);
        // Keep adjacent characters in one run so contextual substitutions cross character boundaries.
        Font current=chain.getFirst().font();
        int start=0;
        for (int i=0;i<text.length();) {
            int cp=text.codePointAt(i);
            Font next=Character.getType(cp)==Character.FORMAT ? current : select(cp).font();
            if (next!=current) {
                if (start<i) attributed.addAttribute(TextAttribute.FONT,current,start,i);
                start=i;
                current=next;
            }
            i+=Character.charCount(cp);
        }
        attributed.addAttribute(TextAttribute.FONT,current,start,text.length());
        var layout=new TextLayout(attributed.getIterator(),CONTEXT);
        var path=GlyphOutline.path(layout.getOutline(null).getPathIterator(null),budget);
        return new Run(new Glyph(path,layout.getAdvance()),rtl);
    }
}
