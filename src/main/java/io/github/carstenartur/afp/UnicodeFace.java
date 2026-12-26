package io.github.carstenartur.afp;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.font.ShapeGraphicAttribute;
import java.awt.font.GraphicAttribute;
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
    private final OpenTypeLanguage language;
    private final Map<Integer,Glyph> cache=new HashMap<>();

    UnicodeFace(List<DataObjectFonts.Member> members,float size,int angle,DocumentBudget budget,OpenTypeLanguage language) {
        this.language=language;
        this.chain=members.stream().map(m->new DataObjectFonts.Member(
                m.font().deriveFont(size),m.metrics(),m.links(),m.oid(),m.collection())).toList();
        this.angle=angle;
        this.budget=budget;
    }

    DataObjectFonts.Member explicitFont(String oid,String name) throws IOException {
        for (var member:chain) {
            if (!member.oid().equals(oid) || name==null && member.collection()) continue;
            if (name==null || member.metrics().names().stream().anyMatch(n->FontLibrary.key(n).equals(FontLibrary.key(name))))
                return member;
        }
        throw new IOException("GLC font identifier or full name mismatch");
    }

    Glyph explicitGlyph(DataObjectFonts.Member member,int id) throws IOException {
        return explicitGlyphs(member,new int[]{id})[0];
    }

    Glyph[] explicitGlyphs(DataObjectFonts.Member member,int[] ids) throws IOException {
        int base=chain.indexOf(member)*65536;
        var missing=new java.util.LinkedHashSet<Integer>();
        for (int id:ids) {
            if (id<0 || id>=member.font().getNumGlyphs()) throw new IOException("Invalid glyph ID");
            if (!cache.containsKey(base+id)) missing.add(id);
        }
        if (!missing.isEmpty() && language.harfBuzz() && (language.customPaint() || member.metrics().colorLayers())) {
            try {
                var painted=HarfBuzzLayout.renderIds(member,List.copyOf(missing),language,angle,budget);
                int i=0;
                for (int id:missing) cache.put(base+id,painted.get(i++));
            } catch (LinkageError e) {
                throw new IOException("Missing native font support. Check JNA, HarfBuzz, Cairo and librsvg",e);
            }
        } else {
            for (int id:missing) cache.put(base+id,render(member,id));
        }
        var result=new Glyph[ids.length];
        for (int i=0;i<ids.length;i++) result[i]=cache.get(base+ids[i]);
        return result;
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
        var result=resolveRun(new int[]{code},variableSpace);
        if (result.length!=1) throw new IOException("Expected a single glyph");
        return result[0];
    }

    Glyph[] resolveRun(int[] codes,Double variableSpace) throws IOException {
        var result=new java.util.ArrayList<Glyph>(codes.length);
        for (int start=0;start<codes.length;) {
            if (codes[start]==32 && variableSpace!=null) {
                result.add(new Glyph(null,variableSpace));
                start++;
                continue;
            }
            var member=select(codes[start]);
            int end=start+1;
            while (end<codes.length && !(codes[end]==32 && variableSpace!=null) && select(codes[end])==member) end++;
            var font=member.font();
            int[] ids=new int[end-start];
            for (int i=start;i<end;i++)
                ids[i-start]=font.createGlyphVector(CONTEXT,Character.toChars(codes[i])).getGlyphCode(0);
            ids=member.metrics().substitute(ids,language,angle==90 || angle==270);
            java.util.Collections.addAll(result,explicitGlyphs(member,ids));
            start=end;
        }
        return result.toArray(Glyph[]::new);
    }

    private Glyph render(DataObjectFonts.Member member,int id) throws IOException {
        var font=member.font();
        var vector=font.createGlyphVector(CONTEXT,new int[]{id});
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
        return new Glyph(GlyphOutline.path(outline.getPathIterator(transform),budget),advance);
    }

    /** Preserve TextLayout ordering and spacing while replacing a localized glyph outline. */
    private void localize(AttributedString attributed,String text) throws IOException {
        if (language.language()==0) return;
        for (int i=0;i<text.length();) {
            int cp=text.codePointAt(i);
            int next=i+Character.charCount(cp);
            if (Character.isLetter(cp) && next==i+1) {
                var member=select(cp);
                var font=member.font();
                int original=font.createGlyphVector(CONTEXT,new char[]{(char)cp}).getGlyphCode(0);
                int[] ids=member.metrics().substitute(new int[]{original},language,false);
                if (ids.length!=1 || ids[0]!=original) {
                    var vector=font.createGlyphVector(CONTEXT,ids);
                    float advance=(float)vector.getGlyphPosition(ids.length).getX();
                    var shape=new ShapeGraphicAttribute(vector.getOutline(),GraphicAttribute.ROMAN_BASELINE,false);
                    var graphic=new GraphicAttribute(GraphicAttribute.ROMAN_BASELINE) {
                        @Override public float getAscent() { return shape.getAscent(); }
                        @Override public float getDescent() { return shape.getDescent(); }
                        @Override public java.awt.Shape getOutline(AffineTransform tx) { return shape.getOutline(tx); }
                        @Override public void draw(java.awt.Graphics2D g,float x,float y) { shape.draw(g,x,y); }
                        @Override public float getAdvance() { return advance; }
                    };
                    attributed.addAttribute(TextAttribute.CHAR_REPLACEMENT,graphic,i,next);
                }
            }
            i=next;
        }
    }

    record Run(Glyph glyph,boolean rtl) {}

    Run shape(byte[] data,int flags,int bidi,Boolean previous) throws IOException {

        String text=decode(data);
        if ((flags&0x80)==0) text=Normalizer.normalize(text,Normalizer.Form.NFC);
        boolean rtl=switch (bidi) {
            case 2,0x12 -> bidi==0x12 && previous!=null ? previous
                    : !new Bidi(text,Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight();
            case 4 -> false;
            case 5 -> true;
            default -> throw new IOException("Unsupported UCT paragraph direction");
        };
        if (language.harfBuzz()) {
            try {
                return new Run(HarfBuzzLayout.shape(text,rtl,chain,language,angle,budget),rtl);
            } catch (LinkageError e) {
                throw new IOException("Missing native UCT support. Check JNA, HarfBuzz, Cairo and librsvg",e);
            }
        }
        if (angle!=0) throw new IOException("Rotated UCT requires withHarfBuzz()");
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
        localize(attributed,text);
        var layout=new TextLayout(attributed.getIterator(),CONTEXT);
        var path=GlyphOutline.path(layout.getOutline(null).getPathIterator(null),budget);
        return new Run(new Glyph(path,layout.getAdvance()),rtl);
    }
}
