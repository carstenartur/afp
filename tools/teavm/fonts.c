// Memory-only FreeType adapter. Each worker owns a single current face.
#include <stdlib.h>
#include <ft2build.h>
#include FT_FREETYPE_H
#include FT_MULTIPLE_MASTERS_H
#include FT_COLOR_H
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
