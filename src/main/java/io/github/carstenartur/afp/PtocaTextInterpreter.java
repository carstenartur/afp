package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import io.github.carstenartur.afp.render.PageModel;

/** Explicitly configured initial text subset; no implicit font or code-page substitution. */
public final class PtocaTextInterpreter extends TextPlacement {
    private Charset charset;
    private java.nio.charset.CharsetDecoder decoder;
    private String fontFamily;
    private double fontSize;
    private java.util.Map<Integer,FocaFace> nativeFonts=java.util.Map.of();
    private FocaFace activeFace;
    private io.github.carstenartur.afp.model.DocumentBudget budget;
    void nativeFonts(java.util.Map<Integer,FocaFace> fonts,
                     io.github.carstenartur.afp.model.DocumentBudget budget) {
        this.nativeFonts=fonts;
        this.budget=budget;
    }
    private io.github.carstenartur.afp.model.FontResource font;
    private java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts = java.util.Map.of();
    public PtocaTextInterpreter(Charset charset, String fontFamily, double fontSize,
                                double inlineScale, double baselineScale) {
        this(new io.github.carstenartur.afp.model.FontResource(fontFamily, charset, fontSize, java.util.Map.of()), inlineScale, baselineScale);
    }

    public PtocaTextInterpreter(io.github.carstenartur.afp.model.FontResource font, double inlineScale, double baselineScale) {
        super(inlineScale,baselineScale);
        if (font != null) configureFont(font);
    }

    /** Explicit external mapping; AFP resource mapping is a separate concern. */
    public void localFonts(java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> fonts) {
        localFonts = java.util.Map.copyOf(fonts);
    }

    @Override public void selectFont(int localId) throws IOException {
        var nativeFont=nativeFonts.get(localId);
        if (nativeFont!=null) {
            activeFace=nativeFont;
            return;
        }
        var selected = localFonts.get(localId);
        if (selected == null) throw new IOException("Unresolved local font: " + localId);
        configureFont(selected);
    }

    private void configureFont(io.github.carstenartur.afp.model.FontResource selected) {
        activeFace=null;
        font = selected;
        if (!selected.charset().equals(charset)) {
            charset = selected.charset();
            decoder = decoder(charset);
        }
        fontFamily = selected.family();
        fontSize = selected.size();
    }

    private String previousOid,previousName;

    @Override public void glyphChain(GlyphChain chain) throws IOException {
        if (inline==null || baseline==null || !(activeFace instanceof UnicodeFace unicode))
            throw new IOException("GLC requires a positioned Unicode font");
        String oid=chain.oid()==null ? previousOid : chain.oid();
        String name=chain.oid()==null ? previousName : chain.fontName();
        if (oid==null) throw new IOException("GLC without initial font identifier");
        var physical=unicode.explicitFont(oid,name);
        var pending=new ArrayList<PageModel.Mark>();
        var ids=chain.placements().stream().mapToInt(GlyphChain.Placement::glyph).toArray();
        var glyphs=unicode.explicitGlyphs(physical,ids);
        int index=0;
        for (var p:chain.placements()) {
            var glyph=glyphs[index++];
            place(glyph,inline+p.inline()*inlineScale,baseline-p.offset()*baselineScale,pending);
        }
        resolved.addAll(pending);
        previousOid=oid;
        previousName=name;
        inline+=chain.advance()*inlineScale;
    }

    private Boolean paragraphRtl;

    @Override public void complexText(int flags,int bidi,int glyphs,int alternate,byte[] data) throws IOException {
        if (data.length==0) {
            if ((flags&8)!=0) paragraphRtl=null;
            return;
        }
        if (bidi==0x20 && glyphs==0x20) { transparentData(data); return; }
        if (inline==null || baseline==null || !(activeFace instanceof UnicodeFace unicode) || glyphs!=1)
            throw new IOException("UCT requires position, Unicode font and glyph processing");
        var run=unicode.shape(data,flags,bidi,paragraphRtl);
        boolean useAlternate=run.rtl() && (flags&0x40)!=0;
        if (useAlternate && (flags&0x20)==0 && alternate<0) throw new IOException("Invalid absolute UCT position");
        double target=useAlternate ? alternate*inlineScale+((flags&0x20)!=0 ? inline : 0) : inline;
        place(run.glyph(),useAlternate ? target-run.glyph().advance() : target,resolved);
        if ((flags&0x10)==0) inline=useAlternate ? target : target+run.glyph().advance();
        paragraphRtl=run.rtl();
    }

    private void place(FocaFace.Glyph glyph,double x,List<PageModel.Mark> output) throws IOException {
        place(glyph,x,baseline,output);
    }

    private void place(FocaFace.Glyph glyph,double x,double y,List<PageModel.Mark> output) throws IOException {
        var mask=tint(glyph.mask());
        if (mask!=null) {
            if (mask instanceof PageModel.Image image)
                budget.reserveRaster(image.pixelWidth(),image.pixelHeight());
            else if (mask instanceof PageModel.Path path)
                budget.reserveOutlineSegments(path.segments().size());
            for (var layer:glyph.overlays()) {
                if (layer instanceof PageModel.Path path) budget.reserveOutlineSegments(path.segments().size());
                else if (layer instanceof PageModel.Image image) budget.reserveRaster(image.pixelWidth(),image.pixelHeight());
            }
            var translation=new io.github.carstenartur.afp.model.Transform(1,0,0,1,x,y);
            var state=io.github.carstenartur.afp.model.GraphicsState.INITIAL
                    .concatenate(glyphTransform(y).compose(translation));
            output.add(new PageModel.Positioned(mask,state));
            for (var layer:glyph.overlays()) output.add(new PageModel.Positioned(layer,state));
        }
    }

    @Override public void transparentData(byte[] data) throws IOException {
        if (inline == null || baseline == null) {
            throw new IOException("Text requires explicit inline and baseline position");
        }
        if (activeFace!=null) {
            double x=inline;
            var pending=new ArrayList<PageModel.Mark>();
            int[] codes=activeFace.codes(data);
            Double space=spaceSet ? variableSpaceIncrement : null;
            var run=activeFace instanceof UnicodeFace unicode ? unicode.resolveRun(codes,space) : null;
            for (int i=0;i<(run==null ? codes.length : run.length);i++) {
                var glyph=run==null ? activeFace.resolve(codes[i],space) : run[i];
                place(glyph,x,pending);
                x+=glyph.advance();
            }
            resolved.addAll(pending);
            inline=x;
            return;
        }
        if (font == null) throw new IOException("Text requires an explicitly selected font");
        logicalText(decoder.decode(ByteBuffer.wrap(data)).toString(),fontFamily,fontSize,font::advance);
    }

    private static java.nio.charset.CharsetDecoder decoder(Charset charset) {
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }


}
