// Memory-only FreeType adapter. Each worker owns a single current face.
#include <stdlib.h>
#include <ft2build.h>
#include FT_FREETYPE_H
#include FT_MULTIPLE_MASTERS_H
#include FT_COLOR_H
#include FT_OUTLINE_H
#include "md5.h"

#define API(name) __attribute__((export_name(#name)))
static FT_Library library;
static FT_Face face;
static unsigned char *source;

API(allocate) void *allocate(unsigned size) {
    if (face) FT_Done_Face(face);
    face = NULL;
    free(source);
    source = malloc(size);
    return source;
}

// MO:DCA resource identifier only. Never used to authenticate a resource.
API(fingerprint) void *fingerprint(unsigned size) {
    static unsigned char digest[16];
    MD5_CTX ctx;
    MD5_Init(&ctx);
    MD5_Update(&ctx, source, size);
    MD5_Final(digest, &ctx);
    return digest;
}

API(loadFace) int loadFace(unsigned size, unsigned pixels, unsigned palette) {
    if (!library && FT_Init_FreeType(&library)) return 0;
    if (FT_New_Memory_Face(library, source, size, 0, &face)) return 0;
    if (FT_Get_FSType_Flags(face) & (FT_FSTYPE_RESTRICTED_LICENSE_EMBEDDING | FT_FSTYPE_BITMAP_EMBEDDING_ONLY)) return 0;
    if (palette && FT_HAS_COLOR(face) && FT_Palette_Select(face,palette,NULL)) return 0;
    return pixels && pixels<=1024 && !FT_Set_Pixel_Sizes(face,0,pixels);
}

API(axis) int axis(unsigned tag, long value) {
    FT_MM_Var *mm;
    if (!FT_HAS_MULTIPLE_MASTERS(face)) return 1;
    if (FT_Get_MM_Var(face,&mm)) return 0;
    FT_Fixed coords[64];
    int ok = mm->num_axis<=64 && !FT_Get_Var_Design_Coordinates(face,mm->num_axis,coords);
    for (unsigned i=0; ok && i<mm->num_axis; ++i) {
        if (mm->axis[i].tag!=tag) continue;
        coords[i]=value;
        ok = !FT_Set_Var_Design_Coordinates(face,mm->num_axis,coords);
    }
    FT_Done_MM_Var(library,mm);
    return ok;
}

API(label) char *label(void) {
    static char name[129];
    return name;
}

API(render) int *render(int id, int vertical) {
    static int info[7];
    if (id<0) {
        id=FT_Get_Name_Index(face,label());
        if (!id) return NULL;
    }
    if (id>=face->num_glyphs || FT_Load_Glyph(face,id,FT_LOAD_NO_HINTING|FT_LOAD_COLOR)) return NULL;
    FT_GlyphSlot slot=face->glyph;
    FT_Glyph_Metrics m=slot->metrics;
    if (m.width>4096*64 || m.height>4096*64 || FT_Render_Glyph(slot,FT_RENDER_MODE_NORMAL)) return NULL;
    FT_Bitmap b=slot->bitmap;
    if (b.pitch<0 || (b.pixel_mode!=FT_PIXEL_MODE_GRAY && b.pixel_mode!=FT_PIXEL_MODE_BGRA)) return NULL;
    info[0]=b.width; info[1]=b.rows;
    info[2]=vertical ? m.vertBearingX/64 : slot->bitmap_left;
    info[3]=vertical ? m.vertBearingY/64 : -slot->bitmap_top;
    info[4]=(int)b.buffer; info[5]=b.pitch; info[6]=b.pixel_mode==FT_PIXEL_MODE_BGRA;
    return info;
}

// A bounded prefix stream in design units. Positive opcodes are FreeType paint
// formats. -1 carries flat vector layers. -2 requests the bitmap fallback.
static int stream[262144], used, nodes;
static FT_Color *colors;
static FT_Palette_Data palette_data;
static int put(int v) {
    if (used>=sizeof(stream)/sizeof(*stream)) return 0;
    stream[used++]=v;
    return 1;
}
static int point(const FT_Vector *p) { return put(p->x) && put(p->y); }
static int move(const FT_Vector *p,void *ctx) { return !(put(1) && point(p)); }
static int line(const FT_Vector *p,void *ctx) { return !(put(2) && point(p)); }
static int quad(const FT_Vector *a,const FT_Vector *b,void *ctx) {
    return !(put(3) && point(a) && point(b));
}
static int cubic(const FT_Vector *a,const FT_Vector *b,const FT_Vector *c,void *ctx) {
    return !(put(4) && point(a) && point(b) && point(c));
}
static int outline(unsigned id) {
    const FT_Outline_Funcs funcs={move,line,quad,cubic,0,0};
    if (FT_Load_Glyph(face,id,FT_LOAD_NO_SCALE|FT_LOAD_NO_BITMAP) ||
        face->glyph->format!=FT_GLYPH_FORMAT_OUTLINE) return 0;
    return !FT_Outline_Decompose(&face->glyph->outline,&funcs,NULL) && put(0);
}
static int color(unsigned index,int alpha) {
    FT_Color c={0,0,0,255};
    if (index!=65535) {
        if (!colors || index>=palette_data.num_palette_entries) return 0;
        c=colors[index];
    }
    if (alpha<0 || alpha>16384) return 0;
    return put(((unsigned)(c.alpha*alpha+8192)/16384<<24)|(c.red<<16)|(c.green<<8)|c.blue);
}
static int stops(FT_ColorLine line) {
    FT_ColorStopIterator iter=line.color_stop_iterator;
    if (!iter.num_color_stops || iter.num_color_stops>256 ||
        !put(line.extend) || !put(iter.num_color_stops)) return 0;
    for (unsigned i=0;i<iter.num_color_stops;i++) {
        FT_ColorStop s;
        if (!FT_Get_Colorline_Stops(face,&s,&iter) || !put(s.stop_offset) ||
            !color(s.color.palette_index,s.color.alpha)) return 0;
    }
    return 1;
}
static int clipped_paint(unsigned,FT_OpaquePaint,unsigned);
static int paint(FT_OpaquePaint ref,unsigned depth) {
    FT_COLR_Paint p;
    if (depth>32 || ++nodes>2048 || !FT_Get_Paint(face,ref,&p) || !put(p.format)) return 0;
    switch (p.format) {
    case FT_COLR_PAINTFORMAT_COLR_LAYERS: {
        FT_LayerIterator iter=p.u.colr_layers.layer_iterator;
        if (!put(iter.num_layers)) return 0;
        for (unsigned i=0;i<iter.num_layers;i++) {
            FT_OpaquePaint child={0};
            if (!FT_Get_Paint_Layers(face,&iter,&child) || !paint(child,depth+1)) return 0;
        }
        return 1;
    }
    case FT_COLR_PAINTFORMAT_SOLID:
        return color(p.u.solid.color.palette_index,p.u.solid.color.alpha);
    case FT_COLR_PAINTFORMAT_LINEAR_GRADIENT: {
        FT_PaintLinearGradient g=p.u.linear_gradient;
        return point(&g.p0) && point(&g.p1) && point(&g.p2) && stops(g.colorline);
    }
    case FT_COLR_PAINTFORMAT_RADIAL_GRADIENT: {
        FT_PaintRadialGradient g=p.u.radial_gradient;
        return point(&g.c0) && put(g.r0) && point(&g.c1) && put(g.r1) && stops(g.colorline);
    }
    case FT_COLR_PAINTFORMAT_SWEEP_GRADIENT: {
        FT_PaintSweepGradient g=p.u.sweep_gradient;
        return point(&g.center) && put(g.start_angle) && put(g.end_angle) && stops(g.colorline);
    }
    case FT_COLR_PAINTFORMAT_GLYPH:
        return outline(p.u.glyph.glyphID) && paint(p.u.glyph.paint,depth+1);
    case FT_COLR_PAINTFORMAT_COLR_GLYPH: {
        FT_OpaquePaint child={0};
        return FT_Get_Color_Glyph_Paint(face,p.u.colr_glyph.glyphID,FT_COLOR_NO_ROOT_TRANSFORM,&child)
            && clipped_paint(p.u.colr_glyph.glyphID,child,depth+1);
    }
    case FT_COLR_PAINTFORMAT_TRANSFORM: {
        FT_Affine23 a=p.u.transform.affine;
        return put(a.xx)&&put(a.yx)&&put(a.xy)&&put(a.yy)&&put(a.dx)&&put(a.dy)&&paint(p.u.transform.paint,depth+1);
    }
    case FT_COLR_PAINTFORMAT_TRANSLATE:
        return put(p.u.translate.dx)&&put(p.u.translate.dy)&&paint(p.u.translate.paint,depth+1);
    case FT_COLR_PAINTFORMAT_SCALE: {
        FT_PaintScale a=p.u.scale;
        return put(a.scale_x)&&put(a.scale_y)&&put(a.center_x)&&put(a.center_y)&&paint(a.paint,depth+1);
    }
    case FT_COLR_PAINTFORMAT_ROTATE: {
        FT_PaintRotate a=p.u.rotate;
        return put(a.angle)&&put(a.center_x)&&put(a.center_y)&&paint(a.paint,depth+1);
    }
    case FT_COLR_PAINTFORMAT_SKEW: {
        FT_PaintSkew a=p.u.skew;
        return put(a.x_skew_angle)&&put(a.y_skew_angle)&&put(a.center_x)&&put(a.center_y)&&paint(a.paint,depth+1);
    }
    case FT_COLR_PAINTFORMAT_COMPOSITE:
        return put(p.u.composite.composite_mode) && paint(p.u.composite.backdrop_paint,depth+1)
            && paint(p.u.composite.source_paint,depth+1);
    default: return 0;
    }
}

// A v1 clip box is in scaled 26.6 coordinates. Emit the four corners in
// design units as an ordinary clip path, including for nested PaintColrGlyph.
static int clipped_paint(unsigned glyph,FT_OpaquePaint ref,unsigned depth) {
    FT_ClipBox box;
    if (FT_Get_Color_Glyph_ClipBox(face,glyph,&box)) {
        FT_Vector corners[]={box.bottom_left,box.top_left,box.top_right,box.bottom_right};
        if (!put(FT_COLR_PAINTFORMAT_GLYPH)) return 0;
        for (int i=0;i<4;i++) {
            if (!put(i?2:1) || !put(FT_DivFix(corners[i].x,face->size->metrics.x_scale)) ||
                !put(FT_DivFix(corners[i].y,face->size->metrics.y_scale))) return 0;
        }
        if (!put(0)) return 0;
    }
    return paint(ref,depth);
}

API(vector) int *vector(int id,int vertical,int palette) {
    used=4;
    nodes=0;
    if (id<0) {
        id=FT_Get_Name_Index(face,label());
        if (!id) return NULL;
    }
    if (id>=face->num_glyphs) return NULL;
    if (!FT_IS_SCALABLE(face)) { put(-2); stream[0]=used; return stream; }
    if (FT_Load_Glyph(face,id,FT_LOAD_NO_SCALE|FT_LOAD_NO_BITMAP)) return NULL;
    FT_Glyph_Metrics m=face->glyph->metrics;
    stream[1]=face->units_per_EM;
    stream[2]=vertical ? m.vertBearingX-m.horiBearingX : 0;
    stream[3]=vertical ? m.vertBearingY+m.horiBearingY : 0;
    colors=NULL;
    if (FT_HAS_COLOR(face) && !FT_Palette_Data_Get(face,&palette_data) &&
        FT_Palette_Select(face,palette,&colors)) return NULL;
    FT_OpaquePaint root={0};
    if (FT_Get_Color_Glyph_Paint(face,id,FT_COLOR_NO_ROOT_TRANSFORM,&root)) {
        if (!clipped_paint(id,root,0)) return NULL;
    } else {
        FT_LayerIterator iter={0};
        unsigned glyph,index;
        put(-1);
        while (FT_Get_Color_Glyph_Layer(face,id,&glyph,&index,&iter)) {
            if (++nodes>2048 || !color(index,16384) || !outline(glyph)) return NULL;
        }
        if (!nodes && (!put(-16777216) || !outline(id))) return NULL;
    }
    stream[0]=used;
    return stream;
}
