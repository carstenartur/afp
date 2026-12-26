package io.github.carstenartur.afp;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;

/** Transparent Cairo ARGB32 intermediate. The page model uses straight alpha. */
final class GlyphCanvas implements AutoCloseable {
    interface Cairo extends Library {
        Pointer cairo_image_surface_create(int format,int width,int height);
        Pointer cairo_image_surface_get_data(Pointer surface);
        void cairo_surface_flush(Pointer surface);
        void cairo_surface_mark_dirty(Pointer surface);
        void cairo_surface_destroy(Pointer surface);
        int cairo_surface_status(Pointer surface);
        Pointer cairo_create(Pointer surface);
        int cairo_status(Pointer cr);
        void cairo_destroy(Pointer cr);
        void cairo_save(Pointer cr);
        void cairo_restore(Pointer cr);
        void cairo_scale(Pointer cr,double x,double y);
        void cairo_translate(Pointer cr,double x,double y);
        void cairo_transform(Pointer cr,double[] matrix);
        void cairo_get_matrix(Pointer cr,double[] matrix);
        void cairo_identity_matrix(Pointer cr);
        void cairo_move_to(Pointer cr,double x,double y);
        void cairo_line_to(Pointer cr,double x,double y);
        void cairo_curve_to(Pointer cr,double a,double b,double c,double d,double e,double f);
        void cairo_close_path(Pointer cr);
        void cairo_rectangle(Pointer cr,double x,double y,double w,double h);
        void cairo_clip(Pointer cr);
        void cairo_push_group(Pointer cr);
        void cairo_pop_group_to_source(Pointer cr);
        void cairo_set_operator(Pointer cr,int mode);
        void cairo_set_source_rgba(Pointer cr,double r,double g,double b,double a);
        void cairo_set_source(Pointer cr,Pointer pattern);
        void cairo_set_source_surface(Pointer cr,Pointer surface,double x,double y);
        void cairo_paint(Pointer cr);
        Pointer cairo_pattern_create_linear(double x0,double y0,double x1,double y1);
        Pointer cairo_pattern_create_radial(double x0,double y0,double r0,double x1,double y1,double r1);
        void cairo_pattern_add_color_stop_rgba(Pointer pattern,double offset,double r,double g,double b,double a);
        void cairo_pattern_set_extend(Pointer pattern,int extend);
        void cairo_pattern_destroy(Pointer pattern);
    }
    static final Cairo C=Native.load("cairo",Cairo.class);
    final Pointer cr;
    final int w,h;
    final DocumentBudget budget;
    private final Pointer surface;

    GlyphCanvas(double width,double height,DocumentBudget budget) throws IOException {
        this.budget=budget;
        w=(int)Math.ceil(width*6);
        h=(int)Math.ceil(height*6);
        GlyphInput.checkSize(w,h,budget);
        surface=C.cairo_image_surface_create(0,w,h);
        cr=C.cairo_create(surface);
        C.cairo_scale(cr,w/width,h/height);
        if (C.cairo_status(cr)!=0) {
            close();
            throw new IOException("Cannot create color glyph canvas");
        }
    }

    void transform(double x,double y,double sx,double sy) {
        C.cairo_translate(cr,x,y);
        C.cairo_scale(cr,sx,sy);
    }

    PageModel.Image image(double left,double top,double width,double height) throws IOException {
        C.cairo_surface_flush(surface);
        if (C.cairo_status(cr)!=0 || C.cairo_surface_status(surface)!=0)
            throw new IOException("Color glyph drawing failed");
        var data=C.cairo_image_surface_get_data(surface).getIntArray(0,w*h);
        for (int i=0;i<data.length;i++) {
            int p=data[i],alpha=p>>>24;
            if (alpha==0 || alpha==255) continue;
            int rgb=p&0xff000000;
            for (int shift=0;shift<=16;shift+=8)
                rgb|=Math.min(255,(((p>>>shift)&255)*255+alpha/2)/alpha)<<shift;
            data[i]=rgb;
        }
        return new PageModel.Image(left,top,width,height,w,h,data);
    }

    @Override public void close() {
        C.cairo_destroy(cr);
        C.cairo_surface_destroy(surface);
    }
}
