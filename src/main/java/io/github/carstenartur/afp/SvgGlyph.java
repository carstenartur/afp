package io.github.carstenartur.afp;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Load just #glyphN. Neither external files nor scripting are part of the glyph profile. */
final class SvgGlyph {
    private interface Rsvg extends Library {
        Pointer rsvg_handle_new_from_data(byte[] bytes,com.sun.jna.NativeLong length,Pointer error);
        int rsvg_handle_get_geometry_for_layer(Pointer handle,String id,double[] viewport,double[] ink,double[] logical,Pointer error);
        int rsvg_handle_render_layer(Pointer handle,Pointer cr,String id,double[] viewport,Pointer error);
    }
    private interface GObject extends Library { void g_object_unref(Pointer object); }
    // GLib keeps RsvgHandle registered across calls. Keep the JNA proxies strongly
    // reachable so a GC between glyphs cannot unload and re-register librsvg.
    private static final Rsvg SVG=Native.load("rsvg-2",Rsvg.class);
    private static final GObject OBJECTS=Native.load("gobject-2.0",GObject.class);
    private SvgGlyph() {}

    static PageModel.Image render(byte[] payload,Pointer face,int palette,int glyph,double x,double y,double em,int units,DocumentBudget budget)
            throws IOException {
        byte[] bytes=GlyphInput.validate(payload,budget,i->HarfBuzzPaint.paletteColor(face,palette,i));
        var handle=SVG.rsvg_handle_new_from_data(bytes,new com.sun.jna.NativeLong(bytes.length),null);
        if (handle==null) throw new IOException("Invalid SVG glyph document");
        try {
            String id="#glyph"+glyph;
            double[] viewport={0,0,units,units},ink=new double[4],logical=new double[4];
            if (SVG.rsvg_handle_get_geometry_for_layer(handle,id,viewport,ink,logical,null)==0)
                throw new IOException("Missing SVG glyph "+id);
            // librsvg includes image extents only in the logical rectangle.
            for (int i=0;i<2;i++) {
                if (logical[i+2]<=0) continue;
                if (ink[i+2]<=0) ink[i]=logical[i];
                double end=Math.max(ink[i]+ink[i+2],logical[i]+logical[i+2]);
                ink[i]=Math.min(ink[i],logical[i]);
                ink[i+2]=end-ink[i];
            }
            // Mask and filter surfaces are clipped in document coordinates by librsvg.
            // Move negative bearings inside the viewport before that clipping occurs.
            String source=new String(bytes,StandardCharsets.UTF_8);
            if ((ink[0]<0 || ink[1]<0) && (source.contains("mask") || source.contains("filter"))) {
                source=source.replaceFirst("^\\uFEFF?(?:<\\?xml[^?]*\\?>)?","");
                byte[] wrapped=("<svg xmlns='http://www.w3.org/2000/svg'><g transform='translate("
                        +(-ink[0])+" "+(-ink[1])+")'>"+source+"</g></svg>").getBytes(StandardCharsets.UTF_8);
                var translated=SVG.rsvg_handle_new_from_data(wrapped,new com.sun.jna.NativeLong(wrapped.length),null);
                if (translated==null) throw new IOException("Invalid SVG glyph viewport");
                OBJECTS.g_object_unref(handle);
                handle=translated;
            } else {
                viewport[0]=-ink[0];
                viewport[1]=-ink[1];
            }
            var layer=handle;
            double scale=em/units,width=ink[2]*scale,height=ink[3]*scale;
            try (var canvas=new GlyphCanvas(width,height,budget)) {
                canvas.transform(0,0,scale,scale);
                if (SVG.rsvg_handle_render_layer(handle,canvas.cr,id,viewport,null)==0)
                    throw new IOException("Cannot render SVG glyph "+id);
                var vector=GlyphVectorOutput.capture(canvas.w,canvas.h,cr->{
                    GlyphCanvas.C.cairo_scale(cr,canvas.w/ink[2],canvas.h/ink[3]);
                    if (SVG.rsvg_handle_render_layer(layer,cr,id,viewport,null)==0)
                        throw new IOException("Cannot export SVG glyph "+id);
                });
                return GlyphVectorOutput.attach(canvas.image(x+ink[0]*scale,y+ink[1]*scale,width,height),vector,budget);
            }
        } finally { OBJECTS.g_object_unref(handle); }
    }
}
