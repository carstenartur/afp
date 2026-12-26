package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.GlyphCanvas.C;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.util.ArrayDeque;

/** Numeric-only SVG replay in the same device space as the Cairo reference. */
final class ColrVector {
    private static final String[] BLEND={"screen","overlay","darken","lighten","color-dodge","color-burn",
            "hard-light","soft-light","difference","exclusion","multiply","hue","saturation","color","luminosity"};
    private final GlyphCanvas canvas;
    private final StringBuilder out=new StringBuilder();
    private final ArrayDeque<Integer> groups=new ArrayDeque<>();
    private boolean fallback;
    private int id;

    ColrVector(GlyphCanvas canvas) {
        this.canvas=canvas;
        out.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 ").append(canvas.w).append(' ')
                .append(canvas.h).append("' preserveAspectRatio='none'><g style='isolation:isolate'>");
    }
    private boolean full() {
        fallback|=out.length()>2_000_000;
        return fallback;
    }
    private double[] matrix() {
        double[] m=new double[6];
        C.cairo_get_matrix(canvas.cr,m);
        return m;
    }
    private String transform() {
        var m=matrix();
        return "matrix("+m[0]+" "+m[1]+" "+m[2]+" "+m[3]+" "+m[4]+" "+m[5]+")";
    }
    String finish() {
        if (full() || !groups.isEmpty()) return null;
        return out.append("</g></svg>").toString();
    }

    void clip(java.awt.Shape shape) {
        if (full()) return;
        out.append("<defs><clipPath id='c").append(++id).append("'><path d='");
        var p=new double[6];
        for (var it=shape.getPathIterator(new AffineTransform(matrix()));!it.isDone();it.next()) {
            if (full()) return;
            int type=it.currentSegment(p);
            out.append("MLQCZ".charAt(type));
            int count=switch (type) {
                case PathIterator.SEG_CLOSE -> 0;
                case PathIterator.SEG_QUADTO -> 4;
                case PathIterator.SEG_CUBICTO -> 6;
                default -> 2;
            };
            for (int i=0;i<count;i++) out.append(p[i]).append(' ');
        }
        out.append("'/></clipPath></defs><g clip-path='url(#c").append(id).append(")'>");
    }
    void endClip() { if (!full()) out.append("</g>"); }
    void group() { groups.push(out.length()); }
    void endGroup(int mode) {
        int position=groups.pop();
        if (full()) return;
        String style="isolation:isolate";
        if (mode>=13 && mode<=27) style+=";mix-blend-mode:"+BLEND[mode-13];
        else if (mode!=3) { fallback=true; return; }
        out.insert(position,"<g style='"+style+"'>");
        out.append("</g>");
    }
    private static String hex(int argb) { return "#"+Integer.toHexString((argb&0xffffff)|0x1000000).substring(1); }
    private static String paint(int argb) {
        return " fill='"+hex(argb)+"' fill-opacity='"+((argb>>>24)/255.0)+"'";
    }
    void solid(int color) {
        if (!full()) out.append("<rect width='100%' height='100%'").append(paint(Integer.reverseBytes(color))).append("/>");
    }
    void gradient(String kind,String geometry,int extend,ColrPaint.Stop[] stops) {
        if (full()) return;
        out.append("<defs><").append(kind).append(" id='g").append(++id).append("' gradientUnits='userSpaceOnUse' ")
                .append(geometry).append(" gradientTransform='").append(transform()).append("' spreadMethod='")
                .append(extend==1?"repeat":extend==2?"reflect":"pad").append("'>");
        for (var stop:stops) {
            int argb=Integer.reverseBytes(stop.color());
            out.append("<stop offset='").append(stop.offset()).append("' stop-color='").append(hex(argb))
                    .append("' stop-opacity='").append((argb>>>24)/255.0).append("'/>");
        }
        out.append("</").append(kind).append("></defs><rect width='100%' height='100%' fill='url(#g")
                .append(id).append(")'/>");
    }
    void sweep(double x,double y,double start,double end,AffineTransform inverse,ColrPaint.Stop[] stops,int extend) {
        if (full()) return;
        double radius=1;
        double[] p=new double[2];
        for (int i=0;i<4;i++) {
            p[0]=(i&1)*canvas.w; p[1]=(i>>1)*canvas.h;
            inverse.transform(p,0,p,0,1);
            radius=Math.max(radius,Math.hypot(p[0]-x,p[1]-y)*1.01);
        }
        out.append("<g transform='").append(transform()).append("' shape-rendering='crispEdges'>");
        double step=2*Math.PI/720;
        for (int i=0;i<720;i++) {
            double a=step*i,b=a+step;
            int color=BitmapStrikes.straight(ColrPaint.sweepColor(stops,(a+b)/2,start,end,extend));
            out.append("<path d='M").append(x).append(' ').append(y).append("L").append(x+radius*Math.cos(a))
                    .append(' ').append(y+radius*Math.sin(a)).append("L").append(x+radius*Math.cos(b))
                    .append(' ').append(y+radius*Math.sin(b)).append("Z'").append(paint(color)).append("/>");
        }
        out.append("</g>");
    }
}
