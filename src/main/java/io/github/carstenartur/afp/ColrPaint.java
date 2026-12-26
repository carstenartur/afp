package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.GlyphCanvas.C;
import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.PathIterator;
import java.io.IOException;
import java.lang.ref.Reference;
import java.util.ArrayList;

/** Replay the resolved HarfBuzz COLR v1 paint graph on a bounded Cairo surface. */
final class ColrPaint {
    private interface Six extends Callback {
        void invoke(Pointer f,Pointer data,float a,float b,float c,float d,float e,float g,Pointer user);
    }
    private interface Four extends Callback {
        void invoke(Pointer f,Pointer data,float a,float b,float c,float d,Pointer user);
    }
    private interface Plain extends Callback { void invoke(Pointer f,Pointer data,Pointer user); }
    private interface Clip extends Callback { void invoke(Pointer f,Pointer data,int id,Pointer font,Pointer user); }
    private interface Color extends Callback { void invoke(Pointer f,Pointer data,int fg,int rgba,Pointer user); }
    private interface Group extends Callback { void invoke(Pointer f,Pointer data,int mode,Pointer user); }
    private interface Gradient extends Callback {
        void invoke(Pointer f,Pointer data,Pointer stops,float a,float b,float c,float d,float e,float g,Pointer user);
    }
    private interface Sweep extends Callback {
        void invoke(Pointer f,Pointer data,Pointer stops,float a,float b,float c,float d,Pointer user);
    }
    private interface Api extends Library {
        Pointer hb_paint_funcs_create();
        void hb_paint_funcs_destroy(Pointer f);
        void hb_paint_funcs_set_push_transform_func(Pointer f,Six fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_pop_transform_func(Pointer f,Plain fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_push_clip_rectangle_func(Pointer f,Four fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_push_clip_glyph_func(Pointer f,Clip fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_pop_clip_func(Pointer f,Plain fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_color_func(Pointer f,Color fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_push_group_func(Pointer f,Plain fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_pop_group_func(Pointer f,Group fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_linear_gradient_func(Pointer f,Gradient fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_radial_gradient_func(Pointer f,Gradient fn,Pointer data,Pointer destroy);
        void hb_paint_funcs_set_sweep_gradient_func(Pointer f,Sweep fn,Pointer data,Pointer destroy);
        int hb_color_line_get_color_stops(Pointer line,int start,Pointer count,Pointer stops);
        int hb_color_line_get_extend(Pointer line);
        void hb_font_paint_glyph(Pointer font,int glyph,Pointer funcs,Pointer data,int palette,int foreground);
    }
    private static final Api HB=Native.load("harfbuzz",Api.class);
    // OpenType CompositeMode order to cairo_operator_t.
    private static final int[] OPERATORS={0,1,6,2,7,3,8,4,9,5,10,11,12,15,16,17,18,19,20,21,22,23,24,14,25,26,27,28};
    private final GlyphCanvas canvas;
    private final Pointer cr;
    private final ColrVector vector;
    private final HarfBuzzPaint painter;
    private final ArrayList<Callback> callbacks=new ArrayList<>();
    private IOException failure;
    private int actions=16384;
    private int groups;

    ColrPaint(GlyphCanvas canvas,HarfBuzzPaint painter) {
        this.canvas=canvas;
        cr=canvas.cr;
        vector=new ColrVector(canvas);
        this.painter=painter;
    }

    private interface Action { void run() throws IOException; }
    private void run(Action action) {
        if (failure!=null) return;
        try {
            if (--actions<0) throw new IOException("COLR operation limit exceeded");
            action.run();
        } catch (IOException e) { failure=e; }
        catch (RuntimeException | LinkageError e) { failure=new IOException("Invalid COLR operation",e); }
    }

    private <T extends Callback> T keep(T callback) {
        callbacks.add(callback);
        return callback;
    }

    String render(Pointer font,int glyph,int palette) throws IOException {
        var f=HB.hb_paint_funcs_create();
        try {
            Plain pop=keep((a,b,u)->run(()->C.cairo_restore(cr)));
            HB.hb_paint_funcs_set_push_transform_func(f,keep((a,b,xx,yx,xy,yy,dx,dy,u)->run(()->{
                C.cairo_save(cr);
                C.cairo_transform(cr,new double[]{xx,yx,xy,yy,dx,dy});
            })),null,null);
            HB.hb_paint_funcs_set_pop_transform_func(f,pop,null,null);
            HB.hb_paint_funcs_set_push_clip_rectangle_func(f,keep((a,b,x,y,r,t,u)->run(()->{
                C.cairo_save(cr);
                vector.clip(new java.awt.geom.Rectangle2D.Double(x,y,r-x,t-y));
                C.cairo_rectangle(cr,x,y,r-x,t-y);
                C.cairo_clip(cr);
            })),null,null);
            HB.hb_paint_funcs_set_push_clip_glyph_func(f,keep((a,b,id,face,u)->run(()->clip(face,id))),null,null);
            HB.hb_paint_funcs_set_pop_clip_func(f,keep((a,b,u)->run(()->{
                vector.endClip();
                C.cairo_restore(cr);
            })),null,null);
            HB.hb_paint_funcs_set_color_func(f,keep((a,b,fg,color,u)->run(()->{
                vector.solid(color);
                C.cairo_set_source_rgba(cr,channel(color,8),channel(color,16),channel(color,24),channel(color,0));
                C.cairo_paint(cr);
            })),null,null);
            HB.hb_paint_funcs_set_push_group_func(f,keep((a,b,u)->run(()->{
                if (++groups>32) throw new IOException("COLR group limit exceeded");
                canvas.budget.reserveRaster(canvas.w,canvas.h);
                C.cairo_save(cr);
                vector.group();
                C.cairo_push_group(cr);
            })),null,null);
            HB.hb_paint_funcs_set_pop_group_func(f,keep((a,b,mode,u)->run(()->{
                if (--groups<0 || mode<0 || mode>=OPERATORS.length) throw new IOException("Invalid COLR group");
                vector.endGroup(mode);
                C.cairo_pop_group_to_source(cr);
                C.cairo_set_operator(cr,OPERATORS[mode]);
                C.cairo_paint(cr);
                C.cairo_restore(cr);
            })),null,null);
            HB.hb_paint_funcs_set_linear_gradient_func(f,keep((a,b,line,x,y,x1,y1,x2,y2,u)->run(()->{
                double dx=x1-x,dy=y1-y,vx=x2-x,vy=y2-y;
                double length=vx*vx+vy*vy;
                if (length==0) throw new IOException("Degenerate linear gradient");
                double skew=(vx*dx+vy*dy)/length;
                double right=x+dx-skew*vx,bottom=y+dy-skew*vy;
                gradient(line,C.cairo_pattern_create_linear(x,y,right,bottom),"linearGradient",
                        "x1='"+x+"' y1='"+y+"' x2='"+right+"' y2='"+bottom+"'");
            })),null,null);
            HB.hb_paint_funcs_set_radial_gradient_func(f,keep((a,b,line,x,y,r,x1,y1,r1,u)->run(()->
                    gradient(line,C.cairo_pattern_create_radial(x,y,r,x1,y1,r1),"radialGradient",
                            "fx='"+x+"' fy='"+y+"' fr='"+r+"' cx='"+x1+"' cy='"+y1+"' r='"+r1+"'"))),null,null);
            HB.hb_paint_funcs_set_sweep_gradient_func(f,keep((a,b,line,x,y,start,end,u)->run(()->
                    sweep(line,x,y,start,end))),null,null);
            HB.hb_font_paint_glyph(font,glyph,f,null,palette,0x000000ff);
            if (failure!=null) throw failure;
            if (groups!=0) throw new IOException("Incomplete COLR group");
            return vector.finish();
        } finally {
            HB.hb_paint_funcs_destroy(f);
            Reference.reachabilityFence(callbacks);
        }
    }

    private void clip(Pointer font,int id) throws IOException {
        C.cairo_save(cr);
        var shape=AffineTransform.getScaleInstance(65536,-65536).createTransformedShape(painter.clip(font,id));
        vector.clip(shape);
        var it=shape.getPathIterator(null);
        double[] p=new double[6];
        double x=0,y=0;
        for (;!it.isDone();it.next()) {
            switch (it.currentSegment(p)) {
                case PathIterator.SEG_MOVETO -> C.cairo_move_to(cr,x=p[0],y=p[1]);
                case PathIterator.SEG_LINETO -> C.cairo_line_to(cr,x=p[0],y=p[1]);
                case PathIterator.SEG_QUADTO -> {
                    C.cairo_curve_to(cr,(x+2*p[0])/3,(y+2*p[1])/3,(p[2]+2*p[0])/3,(p[3]+2*p[1])/3,p[2],p[3]);
                    x=p[2]; y=p[3];
                }
                case PathIterator.SEG_CUBICTO -> C.cairo_curve_to(cr,p[0],p[1],p[2],p[3],x=p[4],y=p[5]);
                case PathIterator.SEG_CLOSE -> C.cairo_close_path(cr);
                default -> throw new IOException("Invalid clip path");
            }
        }
        C.cairo_clip(cr);
    }

    record Stop(double offset,int color) {}
    private Stop[] stops(Pointer line) throws IOException {
        int n=HB.hb_color_line_get_color_stops(line,0,null,null);
        if (n<1 || n>1024 || (actions-=n)<0) throw new IOException("Invalid gradient stop count");
        try (var length=new Memory(4);var data=new Memory(12L*n)) {
            length.setInt(0,n);
            HB.hb_color_line_get_color_stops(line,0,length,data);
            if (length.getInt(0)!=n) throw new IOException("Incomplete gradient");
            var result=new Stop[n];
            for (int i=0;i<n;i++) result[i]=new Stop(data.getFloat(12L*i),data.getInt(12L*i+8));
            java.util.Arrays.sort(result,java.util.Comparator.comparingDouble(Stop::offset));
            return result;
        }
    }

    private static double channel(int color,int shift) { return ((color>>>shift)&255)/255.0; }

    private void gradient(Pointer line,Pointer pattern,String kind,String geometry) throws IOException {
        try {
            var stops=stops(line);
            vector.gradient(kind,geometry,HB.hb_color_line_get_extend(line),stops);
            for (var stop:stops) {
                int c=stop.color();
                C.cairo_pattern_add_color_stop_rgba(pattern,stop.offset(),channel(c,8),channel(c,16),channel(c,24),channel(c,0));
            }
            int extend=HB.hb_color_line_get_extend(line);
            C.cairo_pattern_set_extend(pattern,extend==0?3:extend);
            C.cairo_set_source(cr,pattern);
            C.cairo_paint(cr);
        } finally { C.cairo_pattern_destroy(pattern); }
    }

    private void sweep(Pointer line,double x,double y,double start,double end) throws IOException {
        var stops=stops(line);
        int extend=HB.hb_color_line_get_extend(line);
        var matrix=new double[6];
        C.cairo_get_matrix(cr,matrix);
        AffineTransform inverse;
        try { inverse=new AffineTransform(matrix).createInverse(); }
        catch (NoninvertibleTransformException e) { throw new IOException("Singular gradient transform",e); }
        canvas.budget.reserveRaster(canvas.w,canvas.h);
        vector.sweep(x,y,start,end,inverse,stops,extend);
        int[] pixels=new int[canvas.w*canvas.h];
        double[] p=new double[2];
        for (int i=0;i<pixels.length;i++) {
            p[0]=i%canvas.w+0.5;
            p[1]=i/canvas.w+0.5;
            inverse.transform(p,0,p,0,1);
            double angle=Math.atan2(p[1]-y,p[0]-x);
            if (angle<0) angle+=Math.PI*2;
            pixels[i]=sweepColor(stops,angle,start,end,extend);
        }
        var image=C.cairo_image_surface_create(0,canvas.w,canvas.h);
        try {
            if (C.cairo_surface_status(image)!=0) throw new IOException("Sweep gradient allocation failed");
            C.cairo_surface_flush(image);
            C.cairo_image_surface_get_data(image).write(0,pixels,0,pixels.length);
            C.cairo_surface_mark_dirty(image);
            C.cairo_save(cr);
            C.cairo_identity_matrix(cr);
            C.cairo_set_source_surface(cr,image,0,0);
            C.cairo_paint(cr);
            C.cairo_restore(cr);
        } finally { C.cairo_surface_destroy(image); }
    }

    static int sweepColor(Stop[] stops,double angle,double start,double end,int extend) {
        double t=end==start?(angle<start?0:1):(angle-start)/(end-start);
        if (extend==1) t-=Math.floor(t);
        if (extend==2) t=Math.abs(t-2*Math.floor((t+1)/2));
        int lo=0,hi=stops.length;
        while (lo<hi) {
            int mid=(lo+hi)>>>1;
            if (stops[mid].offset()<=t) lo=mid+1; else hi=mid;
        }
        var a=stops[Math.max(0,lo-1)];
        var b=stops[Math.min(lo,stops.length-1)];
        double k=a==b?0:(t-a.offset())/(b.offset()-a.offset());
        double aa=channel(a.color(),0)*(1-k),ab=channel(b.color(),0)*k;
        int argb=(int)Math.round(255*(aa+ab))<<24;
        for (int i=8;i<=24;i+=8)
            argb|=(int)Math.round(255*(channel(a.color(),i)*aa+channel(b.color(),i)*ab))<<(24-i);
        return argb;
    }
}
