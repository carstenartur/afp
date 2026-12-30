package io.github.carstenartur.afp.render;

import io.github.carstenartur.document.Page;
import java.util.List;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.model.GraphicsState;
import java.util.Objects;

/** Resolved page geometry in points (1/72 inch), origin at top left. */
public record PageModel(double width, double height, List<Mark> marks) {
    public PageModel {
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid page dimensions");
        }
        marks = List.copyOf(marks);
    }

    /**
     * Compatibility view for renderers rounding JPEG origins and extents to whole points.
     * Retain fractional geometry for rotated, mirrored or sub-point images.
     */
    public PageModel withWholePointJpegs() {
        java.util.ArrayList<Mark> result=null;
        for (int i=0;i<marks.size();i++) {
            if (!(marks.get(i) instanceof Positioned p) || !(p.mark() instanceof Jpeg jpeg)) continue;
            var state=p.state();
            var t=state.transform();
            if (t.b()!=0 || t.c()!=0 || t.a()*jpeg.width()<1 || t.d()*jpeg.height()<1) continue;
            double width=Math.round(t.a()*jpeg.width()), height=Math.round(t.d()*jpeg.height());
            var rounded=new Transform(width/jpeg.width(),0,0,height/jpeg.height(),Math.round(t.e()),Math.round(t.f()));
            if (rounded.equals(t)) continue;
            if (result==null) result=new java.util.ArrayList<>(marks);
            result.set(i,new Positioned(jpeg,new GraphicsState(rounded,state.clips(),state.fillArgb(),
                    state.strokeArgb(),state.strokeWidth())));
        }
        return result==null ? this : new PageModel(width,height,result);
    }

    /** Rotate resolved content clockwise around a page-space pivot, retaining the viewport. */
    public PageModel rotated(double degrees,double pivotX,double pivotY) {
        var rotation=Transform.rotation(degrees,pivotX,pivotY);
        var result=new java.util.ArrayList<Mark>(marks.size());
        for (var mark:marks) {
            result.add(position(mark, rotation));
        }
        return new PageModel(width,height,result);
    }

    /** Apply an outer placement to a mark and all of its existing clipping paths. */
    public static Positioned position(Mark mark, Transform placement) {
        var state=GraphicsState.INITIAL;
        if (mark instanceof Positioned positioned) {
            state=positioned.state();
            mark=positioned.mark();
        }
        var clips=state.clips().stream().map(clip->new GraphicsState.Clip(
                clip.segments(),placement.compose(clip.transform()))).toList();
        return new Positioned(mark,new GraphicsState(placement.compose(state.transform()),
                clips,state.fillArgb(),state.strokeArgb(),state.strokeWidth()));
    }

    /** Initial display-list subset. More mark types require explicit backend support. */
    public sealed interface Mark permits Text, Line, Path, Positioned, Image, Jpeg {}

    /** Compressed photographic resource with intrinsic dimensions in pixels. */
    public record Jpeg(int width,int height,byte[] bytes) implements Mark {
        public Jpeg {
            if (width<=0 || height<=0 || (long)width*height>16_000_000)
                throw new IllegalArgumentException("Invalid JPEG size");
            bytes=bytes.clone();
        }
        @Override public byte[] bytes() { return bytes.clone(); }
        public int byteCount() { return bytes.length; }
    }

    /** Baseline and logical family. CMYK, when present, is the original packed C/M/Y/K byte quartet.
     * ARGB remains the display approximation for sinks which do not preserve process inks. */
    public record Text(double x, double y, String value, String fontFamily, double size, int argb,
                       boolean nominalSpacing, Integer cmyk) implements Mark {
        public Text(double x,double y,String value,String fontFamily,double size,int argb,boolean nominalSpacing) {
            this(x,y,value,fontFamily,size,argb,nominalSpacing,null);
        }
        public Text(double x,double y,String value,String fontFamily,double size,int argb) {
            this(x,y,value,fontFamily,size,argb,false);
        }
        public Text {
            Objects.requireNonNull(value);
            Objects.requireNonNull(fontFamily);
            finite(x, y, size);
            if (size <= 0) throw new IllegalArgumentException("Invalid font size");
        }
    }

    public record Line(double x1, double y1, double x2, double y2, double width, int argb,
                       Integer cmyk) implements Mark {
        public Line(double x1, double y1, double x2, double y2, double width, int argb) {
            this(x1,y1,x2,y2,width,argb,null);
        }
        public Line {
            finite(x1, y1, x2, y2, width);
            if (width <= 0) throw new IllegalArgumentException("Invalid stroke width");
        }
    }

    public sealed interface Segment permits Move, To, Quad, Cubic, Close {}
    public record Move(double x, double y) implements Segment { public Move { finite(x,y); } }
    public record To(double x, double y) implements Segment { public To { finite(x,y); } }
    public record Quad(double cx, double cy, double x, double y) implements Segment {
        public Quad { finite(cx,cy,x,y); }
    }
    public record Cubic(double cx1, double cy1, double cx2, double cy2, double x, double y) implements Segment {
        public Cubic { finite(cx1,cy1,cx2,cy2,x,y); }
    }
    public record Close() implements Segment {}
    public enum Cap { BUTT, SQUARE, ROUND }
    public enum Join { MITER, BEVEL, ROUND }
    /** Dash lengths in points. Zero-length dots use the selected line cap. */
    public record Stroke(Cap cap, Join join, List<Double> dash) {
        public static final Stroke DEFAULT = new Stroke(Cap.BUTT, Join.MITER, List.of());
        public Stroke {
            Objects.requireNonNull(cap);
            Objects.requireNonNull(join);
            dash = List.copyOf(dash);
            boolean positive = false;
            for (double value : dash) {
                if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid dash");
                positive |= value > 0;
            }
            if (!dash.isEmpty() && !positive) throw new IllegalArgumentException("Empty dash cycle");
        }
    }

    /** Non-solid fills in local path coordinates. */
    public sealed interface Fill permits Image,Gradient {}
    public enum Spread { PAD, REPEAT, REFLECT }
    public record Stop(double offset,int argb,Integer cmyk) {
        public Stop(double offset,int argb) { this(offset,argb,null); }
    }
    public record Gradient(boolean radial,Transform transform,Spread spread,List<Stop> stops) implements Fill {
        public Gradient {
            Objects.requireNonNull(transform);
            Objects.requireNonNull(spread);
            stops=List.copyOf(stops);
            if (stops.size()<2 || stops.getFirst().offset()!=0 || stops.getLast().offset()!=1)
                throw new IllegalArgumentException("Invalid gradient endpoints");
            float last=-1;
            for (var stop : stops) {
                if (!((float)stop.offset()>last)) throw new IllegalArgumentException("Invalid gradient stop");
                last=(float)stop.offset();
            }
        }
    }

    /** Null paint omits fill or stroke. The default winding rule is nonzero. */
    public record Path(List<Segment> segments, Integer fillArgb, Integer strokeArgb, double strokeWidth,
                       boolean evenOdd, Stroke stroke, Fill fillStyle,
                       Integer fillCmyk, Integer strokeCmyk) implements Mark {
        public Path(List<Segment> segments,Integer fill,Integer ink,double width,boolean evenOdd,Stroke stroke,Fill fillStyle) {
            this(segments,fill,ink,width,evenOdd,stroke,fillStyle,null,null);
        }
        public Path(List<Segment> segments,Integer fill,Integer ink,double width,boolean evenOdd,Stroke stroke) {
            this(segments,fill,ink,width,evenOdd,stroke,null);
        }
        public Path(List<Segment> segments,Integer fill,Integer ink,double width,boolean evenOdd) {
            this(segments,fill,ink,width,evenOdd,Stroke.DEFAULT);
        }
        public Path(List<Segment> segments, Integer fillArgb, Integer strokeArgb, double strokeWidth) {
            this(segments,fillArgb,strokeArgb,strokeWidth,false);
        }
        public Path {
            Objects.requireNonNull(stroke);
            if (fillCmyk!=null && fillArgb==null || strokeCmyk!=null && strokeArgb==null)
                throw new IllegalArgumentException("Process color without paint");
            if (fillStyle!=null && (fillArgb==null || fillStyle instanceof Image tile && tile.vector()!=null))
                throw new IllegalArgumentException("Invalid path tile");
            segments = List.copyOf(segments);
            if (segments.isEmpty() || !(segments.getFirst() instanceof Move)) {
                throw new IllegalArgumentException("Path must start with move");
            }
            finite(strokeWidth);
            if (strokeWidth <= 0 || fillArgb == null && strokeArgb == null) {
                throw new IllegalArgumentException("Invalid path paint");
            }
        }
    }

    /** Absolute page-space state; paint is carried by the enclosed mark. */
    public record Positioned(Mark mark, io.github.carstenartur.afp.model.GraphicsState state) implements Mark {
        public Positioned {
            Objects.requireNonNull(mark);
            Objects.requireNonNull(state);
            if (mark instanceof Positioned) throw new IllegalArgumentException("Nested positioned mark");
        }
    }

    /** Optional self-contained vector rendition, always embedded as an isolated image. */
    public record VectorImage(String svg,int rotation) {
        public VectorImage {
            Objects.requireNonNull(svg);
            if (rotation<0 || rotation>=360 || rotation%90!=0) throw new IllegalArgumentException("Invalid rotation");
        }
    }

    /** Straight-alpha display pixels and optional native 0xCCMMYYKK samples.
     * Device-only IOCA retains just the ink array. Its opaque preview is computed on demand. */
    public record Image(double x, double y, double width, double height, int pixelWidth,
                        int pixelHeight, Image.Samples samples, VectorImage vector, Page.CmykProfile sourceProfile)
            implements Mark, Fill, Page.ProcessImage {
        /** Immutable storage shared by every placement of a named resource. */
        public static final class Samples {
            private final int[] argb,cmyk;
            private Samples(int[] argb,int[] cmyk) {
                this.argb = argb == null ? null : argb.clone();
                this.cmyk = cmyk == null ? null : cmyk.clone();
            }
        }
        public Image(double x,double y,double width,double height,int pixelWidth,int pixelHeight,int[] argb) {
            this(x,y,width,height,pixelWidth,pixelHeight,argb,null);
        }
        public Image(double x,double y,double width,double height,int pixelWidth,int pixelHeight,
                     int[] argb,VectorImage vector) {
            this(x,y,width,height,pixelWidth,pixelHeight,argb,vector,null);
        }
        public Image(double x,double y,double width,double height,int pixelWidth,int pixelHeight,
                     int[] argb,VectorImage vector,int[] cmyk) {
            this(x,y,width,height,pixelWidth,pixelHeight,argb,vector,cmyk,null);
        }
        public Image(double x,double y,double width,double height,int pixelWidth,int pixelHeight,
                     int[] argb,VectorImage vector,int[] cmyk,Page.CmykProfile sourceProfile) {
            this(x,y,width,height,pixelWidth,pixelHeight,new Samples(argb,cmyk),vector,sourceProfile);
        }
        public Image {
            finite(x,y,width,height);
            int[] argb=samples.argb, cmyk=samples.cmyk;
            long count=(long)pixelWidth*pixelHeight;
            if (width <= 0 || height <= 0 || pixelWidth <= 0 || pixelHeight <= 0
                    || argb == null && cmyk == null || argb != null && count != argb.length
                    || cmyk != null && (count != cmyk.length || vector != null)
                    || sourceProfile != null && (cmyk == null || argb == null)) {
                throw new IllegalArgumentException("Invalid raster geometry or channels");
            }
        }
        public boolean hasCmyk() { return samples.cmyk != null; }
        public int[] cmyk() { return hasCmyk() ? samples.cmyk.clone() : null; }
        @Override public int ink(int index) {
            if (!hasCmyk()) throw new IllegalStateException("No native process samples");
            return samples.cmyk[index];
        }
        @Override public int alpha(int index) { return samples.argb == null ? 255 : samples.argb[index] >>> 24; }
        @Override public int[] argb() {
            if (samples.argb != null) return samples.argb.clone();
            var preview=new int[samples.cmyk.length];
            copyPixelsTo(preview);
            return preview;
        }
        void copyPixelsTo(int[] target) {
            if (samples.argb != null) System.arraycopy(samples.argb,0,target,0,samples.argb.length);
            else for (int i=0;i<samples.cmyk.length;i++) target[i]=pixel(i);
        }
        /** Place the same raster without making an intermediate defensive copy. */
        public Image placed(double left,double top,double w,double h) {
            if (left==x && top==y && width==w && height==h) return this;
            return new Image(left,top,w,h,pixelWidth,pixelHeight,samples,vector,sourceProfile);
        }
        /** Read one row-major display pixel without exposing the backing array. */
        @Override public int pixel(int index) {
            if (samples.argb != null) return samples.argb[index];
            int ink=samples.cmyk[index], white=255-(ink&255), rgb=0xff;
            for (int shift=24;shift>=8;shift-=8)
                rgb=(rgb<<8) | ((255-((ink>>>shift)&255))*white+127)/255;
            return rgb;
        }
    }

    private static void finite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite geometry");
        }
    }
}
