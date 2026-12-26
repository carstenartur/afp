package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.GlyphCanvas.C;
import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.charset.StandardCharsets;

/** Capture only Cairo's regenerated drawing, never the input XML. */
final class GlyphVectorOutput {
    interface Draw { void draw(Pointer cr) throws IOException; }
    private interface Write extends Callback { int invoke(Pointer data,Pointer bytes,int length); }
    private interface Svg extends Library {
        Pointer cairo_svg_surface_create_for_stream(Write write,Pointer data,double width,double height);
        void cairo_surface_finish(Pointer surface);
    }
    private static final int LIMIT=2_097_152;
    private GlyphVectorOutput() {}

    static PageModel.Image attach(PageModel.Image image,String svg,DocumentBudget budget) throws IOException {
        if (svg==null || svg.length()>LIMIT) return image;
        budget.reserveEncodedBytes(svg.length());
        return new PageModel.Image(image.x(),image.y(),image.width(),image.height(),image.pixelWidth(),
                image.pixelHeight(),image.argb(),new PageModel.VectorImage(svg,0));
    }

    static String capture(int width,int height,Draw draw) throws IOException {
        var api=Native.load("cairo",Svg.class);
        var out=new ByteArrayOutputStream();
        Write write=(data,p,n)->{
            if (n<0 || n>LIMIT-out.size()) return 11;
            out.writeBytes(p.getByteArray(0,n));
            return 0;
        };
        var surface=api.cairo_svg_surface_create_for_stream(write,null,width,height);
        try {
            var cr=C.cairo_create(surface);
            try { draw.draw(cr); }
            finally { C.cairo_destroy(cr); }
            api.cairo_surface_finish(surface);
            if (C.cairo_surface_status(surface)!=0) return null;
            return out.toString(StandardCharsets.UTF_8);
        } finally {
            C.cairo_surface_destroy(surface);
            Reference.reachabilityFence(write);
        }
    }
}
