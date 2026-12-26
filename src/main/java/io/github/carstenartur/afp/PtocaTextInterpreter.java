package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.model.Transform;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import io.github.carstenartur.afp.render.PageModel;

/** Explicitly configured initial text subset; no implicit font or code-page substitution. */
public final class PtocaTextInterpreter implements PtocaReader.Listener {
    private Charset charset;
    private java.nio.charset.CharsetDecoder decoder;
    private String fontFamily;
    private double fontSize;
    private double objectWidth,objectHeight;
    void dimensions(double width,double height) { objectWidth=width; objectHeight=height; }

    @Override public void textOrientation(int i,int b) throws IOException {
        if (i<0 || b<0 || i>=21600 || b>=21600 || i%5400!=0 || b%5400!=0
                || (i-b)%10800==0 || objectWidth<=0 || objectHeight<=0)
            throw new IOException("Unsupported text axes or missing object dimensions");
        var next=io.github.carstenartur.afp.model.OrthogonalAxes.fromCorner(i,b,objectWidth,objectHeight);
        // STO keeps the physical presentation point. Project it onto the new unit axes.
        if (inline!=null && baseline!=null) {
            var point=orientation.apply(inline,baseline);
            double x=point.x()-next.e(), y=point.y()-next.f();
            inline=x*next.a()+y*next.b();
            baseline=x*next.c()+y*next.d();
        } else { inline=null; baseline=null; }
        orientation=next;
        reverseBaseline=next.a()*next.d()-next.b()*next.c()<0;
    }
    private boolean reverseBaseline;

    /** Explicit free rotation for callers outside the axis-aligned STO profile. */
    public void rotation(double degrees,double pivotX,double pivotY) {
        orientation(Transform.rotation(degrees,pivotX,pivotY));
    }

    private Transform glyphTransform(double baselineY) {
        return reverseBaseline ? orientation.compose(new Transform(1,0,0,-1,0,2*baselineY)) : orientation;
    }

    private final double inlineScale;
    private final double baselineScale;
    private final List<PageModel.Text> marks = new ArrayList<>();
    private Double inline;
    private double inlineMargin;
    private double variableSpaceIncrement;
    private boolean spaceSet;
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
    private Double baseline;
    private final List<PageModel.Mark> resolved = new ArrayList<>();
    private io.github.carstenartur.afp.model.Transform orientation = io.github.carstenartur.afp.model.Transform.IDENTITY;

    /** Explicit object-space orientation; positions must be re-established after changing axes. */
    public void orientation(io.github.carstenartur.afp.model.Transform transform) {
        orientation = Objects.requireNonNull(transform);
        reverseBaseline=false;
        inline = null;
        baseline = null;
    }

    public List<PageModel.Mark> resolvedMarks() { return List.copyOf(resolved); }

    public PtocaTextInterpreter(Charset charset, String fontFamily, double fontSize,
                                double inlineScale, double baselineScale) {
        this(new io.github.carstenartur.afp.model.FontResource(fontFamily, charset, fontSize, java.util.Map.of()), inlineScale, baselineScale);
    }

    public PtocaTextInterpreter(io.github.carstenartur.afp.model.FontResource font, double inlineScale, double baselineScale) {
        if (!Double.isFinite(inlineScale) || inlineScale <= 0
                || !Double.isFinite(baselineScale) || baselineScale <= 0) {
            throw new IllegalArgumentException("Invalid text metrics");
        }
        if (font != null) configureFont(font);
        this.inlineScale = inlineScale;
        this.baselineScale = baselineScale;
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

    @Override public void variableSpaceIncrement(int coordinate) {
        spaceSet=true;
        variableSpaceIncrement = coordinate * inlineScale;
    }

    @Override public void inlineMargin(int coordinate) { inlineMargin = coordinate * inlineScale; }

    @Override public void absoluteInline(int coordinate) { inline = coordinate * inlineScale; }
    @Override public void relativeInline(int displacement) throws IOException {
        if (inline == null) throw new IOException("Relative movement requires known inline position");
        double next = inline + displacement * inlineScale;
        if (!Double.isFinite(next)) throw new IOException("Invalid inline position");
        inline = next;
    }
    @Override public void absoluteBaseline(int coordinate) { baseline = coordinate * baselineScale; }

    @Override public void relativeBaseline(int displacement) throws IOException {
        if (baseline == null) throw new IOException("Relative movement requires known baseline position");
        double next = baseline + displacement * baselineScale;
        if (!Double.isFinite(next)) throw new IOException("Invalid baseline position");
        baseline = next;
    }

    @Override public void rule(boolean alongInline, int length, double width) throws IOException {
        if (inline == null || baseline == null) throw new IOException("Rule requires explicit position");
        if (length == 0 || width == 0) return;
        // A stroke is centered by both renderers; PTOCA's current point is the rule edge.
        double extent = length * (alongInline ? inlineScale : baselineScale);
        double thickness = width * (alongInline ? baselineScale : inlineScale);
        PageModel.Line line = alongInline
                ? new PageModel.Line(inline, baseline + thickness / 2, inline + extent,
                        baseline + thickness / 2, Math.abs(thickness), 0xff000000)
                : new PageModel.Line(inline + thickness / 2, baseline, inline + thickness / 2,
                        baseline + extent, Math.abs(thickness), 0xff000000);
        addResolved(line);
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
        var mask=glyph.mask();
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
        String text = decoder.decode(ByteBuffer.wrap(data)).toString();
        if (variableSpaceIncrement != 0 && text.indexOf(' ') >= 0) {
            double position = inline;
            var pending = new ArrayList<PageModel.Text>();
            for (int start = 0; start < text.length();) {
                int end = text.indexOf(' ', start);
                if (end < 0) end = text.length();
                if (end > start) {
                    String run = text.substring(start, end);
                    pending.add(new PageModel.Text(position, baseline, run, fontFamily, fontSize, 0xff000000));
                    var width = font.advance(run);
                    if (width.isEmpty()) throw new IOException("Variable spacing requires known glyph advances");
                    position += width.getAsDouble();
                }
                if (end < text.length()) position += variableSpaceIncrement;
                start = end + 1;
            }
            if (!Double.isFinite(position)) throw new IOException("Invalid inline position");
            for (var mark : pending) addMark(mark);
            inline = position;
            return;
        }
        var mark = new PageModel.Text(inline, baseline,text,fontFamily,fontSize,0xff000000);
        addMark(mark);
        var advance = font.advance(text);
        inline = advance.isPresent() && Double.isFinite(inline + advance.getAsDouble())
                ? inline + advance.getAsDouble() : null;
    }

    private void addMark(PageModel.Text mark) {
        marks.add(mark);
        if (reverseBaseline) resolved.add(new PageModel.Positioned(mark,
                io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(glyphTransform(baseline))));
        else addResolved(mark);
    }

    private void addResolved(PageModel.Mark mark) {
        resolved.add(orientation.equals(io.github.carstenartur.afp.model.Transform.IDENTITY) ? mark
                : new PageModel.Positioned(mark,io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(orientation)));
    }

    private static java.nio.charset.CharsetDecoder decoder(Charset charset) {
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }

    public List<PageModel.Text> marks() { return List.copyOf(marks); }
}
