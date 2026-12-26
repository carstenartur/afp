package io.github.carstenartur.afp;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;

/** Load just #glyphN. Neither external files nor scripting are part of the glyph profile. */
final class SvgGlyph {
    private interface Rsvg extends Library {
        Pointer rsvg_handle_new_from_data(byte[] bytes,com.sun.jna.NativeLong length,Pointer error);
        int rsvg_handle_get_geometry_for_layer(Pointer handle,String id,double[] viewport,double[] ink,double[] logical,Pointer error);
        int rsvg_handle_render_layer(Pointer handle,Pointer cr,String id,double[] viewport,Pointer error);
    }
    private interface GObject extends Library { void g_object_unref(Pointer object); }
    private SvgGlyph() {}

    static PageModel.Image render(byte[] payload,int glyph,double x,double y,double em,int units,DocumentBudget budget)
            throws IOException {
        byte[] bytes=GlyphInput.validate(payload);
        var svg=Native.load("rsvg-2",Rsvg.class);
        var objects=Native.load("gobject-2.0",GObject.class);
        var handle=svg.rsvg_handle_new_from_data(bytes,new com.sun.jna.NativeLong(bytes.length),null);
        if (handle==null) throw new IOException("Invalid SVG glyph document");
        try {
            String id="#glyph"+glyph;
            double[] viewport={0,0,units,units},ink=new double[4];
            if (svg.rsvg_handle_get_geometry_for_layer(handle,id,viewport,ink,new double[4],null)==0)
                throw new IOException("Missing SVG glyph "+id);
            double scale=em/units,width=ink[2]*scale,height=ink[3]*scale;
            try (var canvas=new GlyphCanvas(width,height,budget)) {
                canvas.transform(-ink[0]*scale,-ink[1]*scale,scale,scale);
                if (svg.rsvg_handle_render_layer(handle,canvas.cr,id,viewport,null)==0)
                    throw new IOException("Cannot render SVG glyph "+id);
                return canvas.image(x+ink[0]*scale,y+ink[1]*scale,width,height);
            }
        } finally { objects.g_object_unref(handle); }
    }
}
