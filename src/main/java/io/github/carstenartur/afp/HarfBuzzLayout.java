package io.github.carstenartur.afp;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import java.io.IOException;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

/** Optional native UCT shaper. All pointers and buffers are scoped to one layout. */
final class HarfBuzzLayout implements AutoCloseable {
    private static final Pattern CLUSTER=Pattern.compile("\\X");
    private static final int LTR=4,RTL=5,TTB=6,COMMON=0x5a797979,INHERITED=0x5a696e68;
    // hb_glyph_info_t and hb_glyph_position_t each contain five 32-bit words.
    private static final int STRIDE=20;
    private interface Hb extends Library {
        Pointer hb_blob_create(Pointer data,int length,int mode,Pointer user,Pointer destroy);
        void hb_blob_destroy(Pointer blob);
        Pointer hb_face_create(Pointer blob,int index);
        void hb_face_destroy(Pointer face);
        int hb_face_get_glyph_count(Pointer face);
        Pointer hb_font_create(Pointer face);
        void hb_font_destroy(Pointer font);
        void hb_ot_font_set_funcs(Pointer font);
        void hb_font_set_scale(Pointer font,int x,int y);
        int hb_font_get_glyph_h_advance(Pointer font,int glyph);
        int hb_font_get_glyph_v_advance(Pointer font,int glyph);
        int hb_font_get_glyph_v_origin(Pointer font,int glyph,Pointer x,Pointer y);
        void hb_font_set_ppem(Pointer font,int x,int y);
        Pointer hb_buffer_create();
        void hb_buffer_destroy(Pointer buffer);
        int hb_buffer_allocation_successful(Pointer buffer);
        void hb_buffer_add_utf16(Pointer buffer,Pointer text,int length,int offset,int size);
        void hb_buffer_set_direction(Pointer buffer,int direction);
        void hb_buffer_set_script(Pointer buffer,int script);
        void hb_buffer_set_language(Pointer buffer,Pointer language);
        Pointer hb_ot_tag_to_language(int tag);
        int hb_ot_tag_to_script(int tag);
        Pointer hb_unicode_funcs_get_default();
        int hb_unicode_script(Pointer funcs,int cp);
        int hb_shape_full(Pointer font,Pointer buffer,Pointer features,int count,Pointer shapers);
        int hb_buffer_get_length(Pointer buffer);
        Pointer hb_buffer_get_glyph_infos(Pointer buffer,Pointer length);
        Pointer hb_buffer_get_glyph_positions(Pointer buffer,Pointer length);
    }
    private static final Hb HB=Native.load("harfbuzz",Hb.class);
    private record Span(int start,int end,int level,int script,DataObjectFonts.Member member) {}
    private final HashMap<VerticalMetrics,Pointer> fonts=new HashMap<>();
    private final HashMap<byte[],Memory> copies=new HashMap<>();
    private final HarfBuzzPaint paint;
    private double advance;
    private int remaining=65536;
    private final int angle;
    private final boolean vertical;
    private final OpenTypeLanguage language;

    private HarfBuzzLayout(int angle,OpenTypeLanguage language,DocumentBudget budget) {
        this.angle=angle;
        vertical=angle==90 || angle==270;
        this.language=language;
        paint=new HarfBuzzPaint(language.palette(),budget);

    }

    static FocaFace.Glyph shape(String text,boolean rtl,List<DataObjectFonts.Member> chain,
            OpenTypeLanguage language,int angle,DocumentBudget budget) throws IOException {
        if (text.isEmpty()) return new FocaFace.Glyph(null,0);
        try (var layout=new HarfBuzzLayout(angle,language,budget);var input=new Memory(2L*text.length());
                var features=new Memory(Math.max(1,16L*language.features().size()))) {
            long offset=0;
            for (var entry:language.features().entrySet()) {
                // hb_feature_t covers the complete run, including every cluster of a ligature.
                features.setInt(offset,OpenTypeLanguage.tag(entry.getKey()));
                features.setInt(offset+4,entry.getValue());
                features.setInt(offset+8,0);
                features.setInt(offset+12,-1);
                offset+=16;
            }
            for (int i=0;i<text.length();i++) input.setShort(2L*i,(short)text.charAt(i));
            for (var span:spans(text,rtl,chain)) layout.append(span,input,text.length(),features);
            return layout.paint.finish(layout.advance,angle,budget);
        }
    }

    /** Paint final TRN/GLC IDs without invoking a second shaping pass. */
    static List<FocaFace.Glyph> renderIds(DataObjectFonts.Member member,List<Integer> ids,
            OpenTypeLanguage language,int angle,DocumentBudget budget) throws IOException {
        var result=new ArrayList<FocaFace.Glyph>(ids.size());
        try (var layout=new HarfBuzzLayout(angle,language,budget);var origin=new Memory(8)) {
            var font=layout.font(member);
            for (int id:ids) {
                double x=0,y=0,advance;
                if (layout.vertical) {
                    if (HB.hb_font_get_glyph_v_origin(font,id,origin,origin.share(4))==0)
                        throw new IOException("Missing vertical origin");
                    x=-origin.getInt(0)/65536.0;
                    y=origin.getInt(4)/65536.0;
                    advance=-HB.hb_font_get_glyph_v_advance(font,id)/65536.0;
                } else advance=HB.hb_font_get_glyph_h_advance(font,id)/65536.0;
                layout.paint.append(font,id,x,y,member.font().getNumGlyphs(),member.metrics().colorLayers());
                result.add(layout.paint.finish(advance,angle,budget));
            }
        }
        return result;
    }

    private static boolean ignorable(int cp) {
        return Character.getType(cp)==Character.FORMAT || cp>=0xfe00 && cp<=0xfe0f
                || cp>=0xe0100 && cp<=0xe01ef;
    }

    /** Keep extended graphemes intact and only reorder complete directional runs. */
    private static Span[] spans(String text,boolean rtl,List<DataObjectFonts.Member> chain) throws IOException {
        var bidi=new Bidi(text,rtl ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
        var spans=new ArrayList<Span>();
        var matcher=CLUSTER.matcher(text);
        var unicode=HB.hb_unicode_funcs_get_default();
        int work=1_000_000;
        while (matcher.find()) {
            int start=matcher.start(),end=matcher.end(),level=bidi.getLevelAt(start),script=COMMON;
            var prev=spans.isEmpty()?null:spans.getLast();
            var member=prev==null?chain.getFirst():prev.member();
            int[] codes=matcher.group().codePoints().filter(c->!ignorable(c)).toArray();
            if (codes.length>0) {
                member=null;
                for (var candidate:chain) {
                    if ((work-=codes.length)<0) throw new IOException("UCT fallback work limit exceeded");
                    if (java.util.Arrays.stream(codes).allMatch(candidate.font()::canDisplay)) {
                        member=candidate;
                        break;
                    }
                }
                if (member==null) throw new IOException("No font covers complete UCT grapheme at "+start);
                for (int c:codes) {
                    int s=HB.hb_unicode_script(unicode,c);
                    if (s!=COMMON && s!=INHERITED) { script=s; break; }
                }
            }
            if (prev!=null && prev.level()==level && prev.member()==member &&
                    (script==COMMON || prev.script()==COMMON || prev.script()==script)) {
                if (script==COMMON) script=prev.script();
                start=prev.start();
                spans.removeLast();
            }
            if (spans.size()>=4096) throw new IOException("Too many UCT runs");
            spans.add(new Span(start,end,level,script,member));
        }
        var result=spans.toArray(Span[]::new);
        byte[] levels=new byte[result.length];
        for (int i=0;i<levels.length;i++) levels[i]=(byte)result[i].level();
        Bidi.reorderVisually(levels,0,result,0,result.length);
        return result;
    }

    private Pointer font(DataObjectFonts.Member member) throws IOException {
        var metrics=member.metrics();
        var existing=fonts.get(metrics);
        if (existing!=null) return existing;
        var data=metrics.sfnt();
        var copy=copies.get(data);
        if (copy==null) {
            copy=new Memory(data.length);
            copies.put(data,copy);
            copy.write(0,data,0,data.length);
        }
        // HB_MEMORY_MODE_READONLY. The copy outlives every font referencing it.
        var blob=HB.hb_blob_create(copy,data.length,1,null,null);
        try {
            var face=HB.hb_face_create(blob,metrics.faceIndex());
            try {
                if (HB.hb_face_get_glyph_count(face)!=member.font().getNumGlyphs())
                    throw new IOException("HarfBuzz and Java disagree on font face");
                var font=HB.hb_font_create(face);
                fonts.put(metrics,font);
                HB.hb_ot_font_set_funcs(font);
                int scale=Math.round(member.font().getSize2D()*65536);
                HB.hb_font_set_scale(font,scale,scale);
                int ppem=Math.max(1,Math.round(member.font().getSize2D()*6));
                HB.hb_font_set_ppem(font,ppem,ppem);
                HarfBuzzPaint.configure(font,language);
                return font;
            } finally { HB.hb_face_destroy(face); }
        } finally { HB.hb_blob_destroy(blob); }
    }

    private void append(Span span,Memory input,int length,Memory features) throws IOException {
        var font=font(span.member());
        var buffer=HB.hb_buffer_create();
        try {
            HB.hb_buffer_add_utf16(buffer,input,length,span.start(),span.end()-span.start());
            HB.hb_buffer_set_direction(buffer,vertical?TTB:(span.level()&1)==0?LTR:RTL);
            HB.hb_buffer_set_script(buffer,span.script());
            if (language.language()!=0 && HB.hb_ot_tag_to_script(language.script())==span.script())
                HB.hb_buffer_set_language(buffer,HB.hb_ot_tag_to_language(language.language()));
            if (HB.hb_shape_full(font,buffer,features,language.features().size(),null)==0 || HB.hb_buffer_allocation_successful(buffer)==0)
                throw new IOException("HarfBuzz shaping failed");
            int n=HB.hb_buffer_get_length(buffer);
            if (n<0 || n>remaining) throw new IOException("UCT glyph limit exceeded");
            remaining-=n;
            var info=HB.hb_buffer_get_glyph_infos(buffer,null);
            var positions=HB.hb_buffer_get_glyph_positions(buffer,null);
            var physical=span.member().font();
            double x=vertical?0:advance,y=vertical?advance:0;
            for (int i=0;i<n;i++) {
                long p=(long)i*STRIDE;
                int id=info.getInt(p);
                if (id<=0 || id>=physical.getNumGlyphs()) throw new IOException("Missing shaped glyph");
                paint.append(font,id,x+positions.getInt(p+8)/65536.0,
                        y-positions.getInt(p+12)/65536.0,physical.getNumGlyphs(),span.member().metrics().colorLayers());
                x+=positions.getInt(p)/65536.0;
                y-=positions.getInt(p+4)/65536.0;
            }
            advance=vertical?y:x;
        } finally { HB.hb_buffer_destroy(buffer); }
    }

    @Override public void close() {
        paint.close();
        fonts.values().forEach(HB::hb_font_destroy);
        copies.values().forEach(Memory::close);
    }
}
