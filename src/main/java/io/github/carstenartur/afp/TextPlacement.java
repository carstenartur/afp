package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Shared PTOCA cursor, rule geometry and logical text layout for all font backends. */
abstract class TextPlacement implements PtocaReader.Listener {
    private int ink=0xff000000;
    private Integer cmyk;
    @Override public void textColor(int argb) { textColor(argb,null); }
    @Override public void textColor(int argb,Integer process) {
        ink=argb;
        cmyk=process;
    }

    final PageModel.Text text(double x,double y,String content,String font,double size,boolean nominal) {
        return new PageModel.Text(x,y,content,font,size,ink,nominal,cmyk);
    }

    final PageModel.Mark tint(FocaFace.Glyph glyph,int layer) {
        var mark=layer==0 ? glyph.mask() : glyph.overlays().get(layer-1);
        if (ink==0xff000000 && cmyk==null || glyph.intrinsic().contains(layer)) return mark;
        if (mark instanceof PageModel.Image image) {
            // FOCA raster glyphs are binary masks. Leave the shared strike untouched.
            var pixels=image.argb();
            for (int i=0;i<pixels.length;i++) if (pixels[i]!=0) pixels[i]=ink;
            return new PageModel.Image(image.x(),image.y(),image.width(),image.height(),
                    image.pixelWidth(),image.pixelHeight(),pixels,null,new GocaColor(ink,cmyk).mask(pixels.length));
        }
        if (mark instanceof PageModel.Path p)
            return new PageModel.Path(p.segments(),ink,p.strokeArgb(),p.strokeWidth(),p.evenOdd(),p.stroke(),
                    p.fillStyle(),cmyk,p.strokeCmyk());
        return mark;
    }

    TextPlacement(double inlineScale,double baselineScale) {
        if (!Double.isFinite(inlineScale) || inlineScale <= 0
                || !Double.isFinite(baselineScale) || baselineScale <= 0) {
            throw new IllegalArgumentException("Invalid text metrics");
        }
        this.inlineScale = inlineScale;
        this.baselineScale = baselineScale;
    }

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

    Transform glyphTransform(double baselineY) {
        return reverseBaseline ? orientation.compose(new Transform(1,0,0,-1,0,2*baselineY)) : orientation;
    }

    final double inlineScale;
    final double baselineScale;
    private final List<PageModel.Text> marks = new ArrayList<>();
    Double inline;
    private double inlineMargin;
    private Double increment;
    @Override public void baselineIncrement(int units) { increment=units*baselineScale; }
    @Override public void nextLine() throws IOException {
        if (increment==null || baseline==null) throw new IOException("Missing line metrics");
        baseline+=increment;
        inline=inlineMargin;
    }
    double variableSpaceIncrement;
    boolean spaceSet;
    Double baseline;
    final List<PageModel.Mark> resolved = new ArrayList<>();
    private io.github.carstenartur.afp.model.Transform orientation = io.github.carstenartur.afp.model.Transform.IDENTITY;

    /** Explicit object-space orientation; positions must be re-established after changing axes. */
    public void orientation(io.github.carstenartur.afp.model.Transform transform) {
        orientation = Objects.requireNonNull(transform);
        reverseBaseline=false;
        inline = null;
        baseline = null;
    }

    public List<PageModel.Mark> resolvedMarks() { return List.copyOf(resolved); }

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
                        baseline + thickness / 2, Math.abs(thickness), ink, cmyk)
                : new PageModel.Line(inline + thickness / 2, baseline, inline + thickness / 2,
                        baseline + extent, Math.abs(thickness), ink, cmyk);
        addResolved(line);
    }

    final void logicalText(String text,String fontFamily,double fontSize,
            java.util.function.Function<String,java.util.OptionalDouble> advanceOf) throws IOException {
        if (variableSpaceIncrement != 0 && text.indexOf(' ') >= 0) {
            double position = inline;
            var pending = new ArrayList<PageModel.Text>();
            for (int start = 0; start < text.length();) {
                int end = text.indexOf(' ', start);
                if (end < 0) end = text.length();
                if (end > start) {
                    String run = text.substring(start, end);
                    pending.add(text(position, baseline, run, fontFamily, fontSize, false));
                    var width = advanceOf.apply(run);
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
        var mark = text(inline,baseline,text,fontFamily,fontSize,false);
        addMark(mark);
        var advance = advanceOf.apply(text);
        inline = advance.isPresent() && Double.isFinite(inline + advance.getAsDouble())
                ? inline + advance.getAsDouble() : null;
    }

    final void addMark(PageModel.Text mark) {
        marks.add(mark);
        if (reverseBaseline) resolved.add(new PageModel.Positioned(mark,
                io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(glyphTransform(baseline))));
        else addResolved(mark);
    }

    private void addResolved(PageModel.Mark mark) {
        resolved.add(orientation.equals(io.github.carstenartur.afp.model.Transform.IDENTITY) ? mark
                : new PageModel.Positioned(mark,io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(orientation)));
    }

    public List<PageModel.Text> marks() { return List.copyOf(marks); }
}
