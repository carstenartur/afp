package io.github.carstenartur.afp;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Resolve color sources at the glyph origin, before applying the AFP text orientation. */
final class ColorGlyph {
    private interface Hb extends Library {
        Pointer hb_font_get_face(Pointer font);
        int hb_face_get_upem(Pointer face);
        void hb_font_get_scale(Pointer font,Pointer x,Pointer y);
        int hb_font_get_glyph_extents(Pointer font,int glyph,Pointer box);
        int hb_ot_color_glyph_has_paint(Pointer face,int id);
        Pointer hb_ot_color_glyph_reference_svg(Pointer face,int id);
        Pointer hb_ot_color_glyph_reference_png(Pointer font,int id);
        Pointer hb_blob_get_data(Pointer blob,Pointer size);
        void hb_blob_destroy(Pointer blob);
    }
    private static final Hb HB=Native.load("harfbuzz",Hb.class);
    private ColorGlyph() {}

    private static byte[] read(Pointer blob,DocumentBudget budget) throws IOException {
        try (var length=new Memory(4)) {
            var data=HB.hb_blob_get_data(blob,length);
            int size=length.getInt(0);
            if (size==0) return null;
            if (size<0 || size>4_194_304) throw new IOException("Color glyph payload too large");
            budget.reserveEncodedBytes(size);
            return data.getByteArray(0,size);
        } finally { HB.hb_blob_destroy(blob); }
    }

    static PageModel.Image render(Pointer font,int id,double x,double y,int palette,
            HarfBuzzPaint painter,DocumentBudget budget) throws IOException {
        var face=HB.hb_font_get_face(font);
        boolean colr=HB.hb_ot_color_glyph_has_paint(face,id)!=0;
        byte[] svg=colr?null:read(HB.hb_ot_color_glyph_reference_svg(face,id),budget);
        byte[] png=colr || svg!=null?null:read(HB.hb_ot_color_glyph_reference_png(font,id),budget);
        if (!colr && svg==null && png==null) return null;
        try (var box=new Memory(16)) {
            if (svg!=null) {
                HB.hb_font_get_scale(font,box,box.share(4));
                return SvgGlyph.render(svg,id,x,y,box.getInt(0)/65536.0,HB.hb_face_get_upem(face),budget);
            }
            if (HB.hb_font_get_glyph_extents(font,id,box)==0) throw new IOException("Missing color glyph bounds");
            double left=box.getInt(0)/65536.0,top=-box.getInt(4)/65536.0;
            double width=box.getInt(8)/65536.0,height=-box.getInt(12)/65536.0;
            if (width<=0 || height<=0) throw new IOException("Invalid color glyph size");
            if (colr) {
                try (var canvas=new GlyphCanvas(width,height,budget)) {
                    canvas.transform(-left,-top,1/65536.0,-1/65536.0);
                    new ColrPaint(canvas,painter).render(font,id,palette);
                    return canvas.image(x+left,y+top,width,height);
                }
            }
            if (png.length<33 || java.nio.ByteBuffer.wrap(png).getLong()!=0x89504e470d0a1a0aL)
                throw new IOException("Expected a PNG color strike");
            try (var stream=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
                var decoder=ImageIO.getImageReadersByFormatName("png").next();
                try {
                    decoder.setInput(stream,true,true);
                    int w=decoder.getWidth(0),h=decoder.getHeight(0);
                    GlyphInput.checkSize(w,h,budget);
                    var image=decoder.read(0);
                    return new PageModel.Image(x+left,y+top,width,height,w,h,image.getRGB(0,0,w,h,null,0,w));
                } finally { decoder.dispose(); }
            }
        }
    }

    static PageModel.Image rotate(PageModel.Image image,AffineTransform tx,int angle) {
        if (angle==0) return image;
        var bounds=tx.createTransformedShape(new Rectangle2D.Double(image.x(),image.y(),image.width(),image.height())).getBounds2D();
        int w=image.pixelWidth(),h=image.pixelHeight();
        var src=image.argb();
        var pixels=new int[src.length];
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
            int target=switch (angle) {
                case 90 -> x*h+h-1-y;
                case 180 -> pixels.length-1-y*w-x;
                case 270 -> (w-1-x)*h+y;
                default -> throw new IllegalArgumentException("Expected orthogonal rotation");
            };
            pixels[target]=src[y*w+x];
        }
        return new PageModel.Image(bounds.getX(),bounds.getY(),bounds.getWidth(),bounds.getHeight(),
                angle==180?w:h,angle==180?h:w,pixels);
    }
}
