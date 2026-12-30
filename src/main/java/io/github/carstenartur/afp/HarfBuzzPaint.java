package io.github.carstenartur.afp;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.lang.ref.Reference;
import java.util.ArrayList;

/** Read the same native font instance used for positioning. One painter per layout. */
final class HarfBuzzPaint implements AutoCloseable {
    private interface Point extends Callback {
        void invoke(Pointer funcs,Pointer data,Pointer state,float x,float y,Pointer user);
    }
    private interface Quad extends Callback {
        void invoke(Pointer funcs,Pointer data,Pointer state,float a,float b,float x,float y,Pointer user);
    }
    private interface Cubic extends Callback {
        void invoke(Pointer funcs,Pointer data,Pointer state,float a,float b,float c,float d,float x,float y,Pointer user);
    }
    private interface Close extends Callback {
        void invoke(Pointer funcs,Pointer data,Pointer state,Pointer user);
    }
    private interface Api extends Library {
        Pointer hb_draw_funcs_create();
        void hb_draw_funcs_destroy(Pointer funcs);
        void hb_draw_funcs_set_move_to_func(Pointer funcs,Point cb,Pointer data,Pointer destroy);
        void hb_draw_funcs_set_line_to_func(Pointer funcs,Point cb,Pointer data,Pointer destroy);
        void hb_draw_funcs_set_quadratic_to_func(Pointer funcs,Quad cb,Pointer data,Pointer destroy);
        void hb_draw_funcs_set_cubic_to_func(Pointer funcs,Cubic cb,Pointer data,Pointer destroy);
        void hb_draw_funcs_set_close_path_func(Pointer funcs,Close cb,Pointer data,Pointer destroy);
        void hb_font_draw_glyph(Pointer font,int glyph,Pointer funcs,Pointer data);
        Pointer hb_font_get_face(Pointer font);
        void hb_font_set_variations(Pointer font,Pointer variations,int count);
        int hb_ot_color_glyph_get_layers(Pointer face,int glyph,int start,Pointer count,Pointer layers);
        int hb_ot_color_palette_get_colors(Pointer face,int palette,int start,Pointer count,Pointer colors);
    }
    private static final Api API=Native.load("harfbuzz",Api.class);
    private sealed interface Layer permits Outline,Bitmap {}
    private record Outline(Path2D.Double path,Integer color) implements Layer {}
    private record Bitmap(PageModel.Image image) implements Layer {}
    private final DocumentBudget budget;
    private final ArrayList<Layer> layers=new ArrayList<>();
    private final Pointer funcs;
    private final int palette;
    private int remaining=1_000_000;
    private int layerBudget=65536;
    private double originX,originY;
    private Path2D.Double path=new Path2D.Double();
    private double x(float value) { return originX+value/65536.0; }
    private double y(float value) { return originY-value/65536.0; }

    // Keep callbacks strongly reachable. No Java exception may cross a native callback boundary.
    private final Point move=(f,p,s,a,b,u)->{ if (--remaining>=0) path.moveTo(x(a),y(b)); };
    private final Point line=(f,p,s,a,b,u)->{ if (--remaining>=0) path.lineTo(x(a),y(b)); };
    private final Quad quad=(f,p,s,a,b,c,d,u)->{ if (--remaining>=0) path.quadTo(x(a),y(b),x(c),y(d)); };
    private final Cubic cubic=(f,p,s,a,b,c,d,e,g,u)->{ if (--remaining>=0) path.curveTo(x(a),y(b),x(c),y(d),x(e),y(g)); };
    private final Close closePath=(f,p,s,u)->{ if (--remaining>=0) path.closePath(); };

    HarfBuzzPaint(int palette,DocumentBudget budget) {
        this.budget=budget;
        this.palette=Math.max(0,palette);
        funcs=API.hb_draw_funcs_create();
        API.hb_draw_funcs_set_move_to_func(funcs,move,null,null);
        API.hb_draw_funcs_set_line_to_func(funcs,line,null,null);
        API.hb_draw_funcs_set_quadratic_to_func(funcs,quad,null,null);
        API.hb_draw_funcs_set_cubic_to_func(funcs,cubic,null,null);
        API.hb_draw_funcs_set_close_path_func(funcs,closePath,null,null);
    }

    static Integer paletteColor(Pointer face,int palette,int index) {
        try (var count=new Memory(4);var color=new Memory(4)) {
            count.setInt(0,1);
            API.hb_ot_color_palette_get_colors(face,palette,index,count,color);
            return count.getInt(0)==1?Integer.reverseBytes(color.getInt(0)):null;
        }
    }

    static void configure(Pointer font,OpenTypeLanguage options) {
        if (options.variations().isEmpty()) return;
        try (var coords=new Memory(8L*options.variations().size())) {
            long offset=0;
            for (var axis:options.variations().entrySet()) {
                coords.setInt(offset,OpenTypeLanguage.tag(axis.getKey()));
                coords.setFloat(offset+4,axis.getValue().floatValue());
                offset+=8;
            }
            API.hb_font_set_variations(font,coords,options.variations().size());
        }
    }

    private void save(Integer color) {
        if (path.getCurrentPoint()!=null) {
            layers.add(new Outline(path,color));
            path=new Path2D.Double();
        }
    }

    private void draw(Pointer font,int glyph) throws IOException {
        API.hb_font_draw_glyph(font,glyph,funcs,null);
        if (remaining<0) throw new IOException("Glyph outline limit exceeded");
    }

    Path2D.Double clip(Pointer font,int glyph) throws IOException {
        var old=path;
        double ox=originX,oy=originY;
        try {
            originX=originY=0;
            path=new Path2D.Double();
            draw(font,glyph);
            return path;
        } finally { path=old; originX=ox; originY=oy; }
    }

    void append(Pointer font,int glyph,double x,double y,int glyphCount,VerticalMetrics metrics) throws IOException {
        if (metrics.colorLayers()) {
            var image=ColorGlyph.render(font,glyph,x,y,palette,this,budget,metrics.strikes());
            if (image!=null) {
                save(null);
                layers.add(new Bitmap(image));
                return;
            }
        }
        originX=x;
        originY=y;
        var face=API.hb_font_get_face(font);
        int n=API.hb_ot_color_glyph_get_layers(face,glyph,0,null,null);
        if (n==0) {
            draw(font,glyph);
            return;
        }
        if (n<0 || n>4096 || (layerBudget-=n)<0) throw new IOException("COLR layer limit exceeded");
        save(null);
        try (var count=new Memory(4);var entries=new Memory(8L*n);var color=new Memory(4)) {
            count.setInt(0,n);
            API.hb_ot_color_glyph_get_layers(face,glyph,0,count,entries);
            if (count.getInt(0)!=n) throw new IOException("Incomplete COLR layers");
            for (int i=0;i<n;i++) {
                int id=entries.getInt(8L*i),index=entries.getInt(8L*i+4);
                if (id<0 || id>=glyphCount) throw new IOException("Invalid layer glyph");
                Integer argb=null;
                if (index!=0xffff) {
                    count.setInt(0,1);
                    API.hb_ot_color_palette_get_colors(face,palette,index,count,color);
                    if (count.getInt(0)!=1) throw new IOException("Missing CPAL palette or color");
                    // HarfBuzz packs BGRA from the most to the least significant byte.
                    argb=Integer.reverseBytes(color.getInt(0));
                }
                draw(font,id);
                save(argb);
            }
        }
    }

    FocaFace.Glyph finish(double advance,int angle,DocumentBudget budget) throws IOException {
        save(null);
        var tx=new AffineTransform();
        if (angle==90 || angle==180) tx.translate(advance,0);
        tx.quadrantRotate(angle/90);
        var marks=new ArrayList<PageModel.Mark>();
        var intrinsic=new java.util.HashSet<Integer>();
        for (var item:layers) {
            if (item instanceof Bitmap bitmap) {
                intrinsic.add(marks.size());
                marks.add(ColorGlyph.rotate(bitmap.image(),tx,angle));
                continue;
            }
            var layer=(Outline)item;
            var outline=GlyphOutline.path(layer.path().getPathIterator(tx),budget);
            if (outline!=null) {
                // A palette entry can be black. Only the foreground sentinel inherits text ink.
                if (layer.color()!=null) intrinsic.add(marks.size());
                int argb=layer.color()==null ? 0xff000000 : layer.color();
                marks.add(new PageModel.Path(outline.segments(),argb,null,1));
            }
        }
        layers.clear();
        return new FocaFace.Glyph(marks.isEmpty()?null:marks.removeFirst(),advance,marks,intrinsic);
    }

    @Override public void close() {
        API.hb_draw_funcs_destroy(funcs);
        Reference.reachabilityFence(this);
    }
}
