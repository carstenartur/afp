package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import io.github.carstenartur.afp.render.PageModel;

/** AFPC-0007-06, fixed-metric single-byte raster fonts with one 0-degree orientation. */
public final class FocaRasterFont {
    private static final Charset NAMES = Charset.forName("IBM500");
    private final String key;
    private final FocaCodePageResource page;
    private final Map<String,Glyph> glyphs;
    private final double spaceAdvance;

    record Glyph(PageModel.Image mask, double advance) {}

    private FocaRasterFont(String key, FocaCodePageResource page, Map<String,Glyph> glyphs, double spaceAdvance) {
        this.key = key;
        this.page = page;
        this.glyphs = Map.copyOf(glyphs);
        this.spaceAdvance = spaceAdvance;
    }

    public String key() { return key; }

    /** Caller retains ownership of both complete, standalone resource streams. */
    public static FocaRasterFont read(InputStream characterSet, InputStream codePage) throws IOException {
        var cp = new CodePage();
        new AfpParser().parseCodePageResource(codePage, cp);
        var page = cp.builder.finish();
        cp.descriptor.validateCount(page);
        if (page.control().spaceSection()!=0 || (page.control().useFlags() & ~0x88)!=0)
            throw new IOException("Unsupported code page section or flags");

        String name = name(next(characterSet,0xd3a889),0);
        byte[] descriptor = next(characterSet,0xd3a689);
        if (descriptor.length!=80) throw new IOException("Unsupported font descriptor");
        byte[] control = next(characterSet,0xd3a789);
        if (control.length!=22 || control[0]!=1 || control[1]!=5 || control[2]!=0
                || control[3]!=0 || control[4]!=0 || control[5]!=0 || control[14]!=26
                || control[15]!=28 || control[20]!=22 || control[21]!=8)
            throw new IOException("Unsupported raster font control");
        double sx = scale(u16(control,6)), sy = scale(u16(control,8));
        int alignment = switch(control[16]) {
            case 0 -> 1;
            case 2 -> 4;
            case 3 -> 8;
            default -> throw new IOException("Invalid raster font alignment");
        };
        int count = Byte.toUnsignedInt(control[17])*65536 + u16(control,18);
        if (count<1 || count>0x7fffff) throw new IOException("Invalid font pattern count");
        byte[] map = next(characterSet,0xd3a289);
        if (map.length==0 || map.length%8!=0 || map.length>8000) throw new IOException("Invalid FNM");
        long end = 0;
        for (int i=0;i<map.length;i+=8) {
            int w=u16(map,i)+1, h=u16(map,i+2)+1;
            long start = Integer.toUnsignedLong(ByteBuffer.wrap(map).getInt(i+4))*alignment;
            if (w>256 || h>256 || w%8!=0 || start<end || start+(long)w/8*h>count)
                throw new IOException("Unsupported or overlapping raster box");
            end=start+(long)w/8*h;
        }
        byte[] orientation = next(characterSet,0xd3ae89);
        if (orientation.length!=26 || u16(orientation,2)!=0 || (orientation[12]&0xf8)!=0
                || next(characterSet,0xd3ac89).length!=22)
            throw new IOException("Unsupported font orientation or position");
        byte[] index = next(characterSet,0xd38c89);
        if (index.length==0 || index.length%28!=0 || index.length>28*1000)
            throw new IOException("Invalid font index");
        var data = new ByteArrayOutputStream();
        while (data.size()<count) {
            byte[] part = next(characterSet,0xd3ee89);
            if (part.length==0 || part.length>32759 || part.length>count-data.size())
                throw new IOException("Invalid font pattern length");
            data.writeBytes(part);
        }
        if (!name.equals(name(next(characterSet,0xd3a989),0)) || characterSet.read()!=-1)
            throw new IOException("Mismatched or trailing font data");
        byte[] bits = data.toByteArray();
        var glyphs = new HashMap<String,Glyph>();
        long pixels = 0;
        for (int i=0;i<index.length;i+=28) {
            int offset = 8*u16(index,i+16);
            if (offset>=map.length || u16(index,i+14)!=0 || u16(index,i+24)!=0)
                throw new IOException("Invalid font pattern reference or reserved bytes");
            int w=u16(map,offset)+1, h=u16(map,offset+2)+1;
            pixels+=(long)w*h;
            if (pixels>16_000_000) throw new IOException("Font pixel budget exceeded");
            int start=ByteBuffer.wrap(map).getInt(offset+4)*alignment;
            int flags=orientation[12];
            int advance=(flags&1)!=0 ? u16(orientation,6) : u16(index,i+8);
            int top=(short)((flags&2)!=0 ? u16(orientation,4) : u16(index,i+26));
            int left=(short)((flags&4)!=0 ? u16(orientation,24) : u16(index,i+18));
            if (advance>255 || top<0 || top>256 || Math.abs(left)>256)
                throw new IOException("Unsupported fixed glyph metrics");
            PageModel.Image mask=null;
            if (top!=0) {
                int[] argb=new int[w*h];
                for (int j=0;j<argb.length;j++)
                    if ((bits[start+j/8] & (0x80 >>> (j%8)))!=0) argb[j]=0xff000000;
                mask=new PageModel.Image(left*sx,-top*sy,w*sx,h*sy,w,h,argb);
            }
            if (glyphs.putIfAbsent(name(index,i),new Glyph(mask,advance*sx))!=null)
                throw new IOException("Duplicate font glyph");
        }
        return new FocaRasterFont(name+"/"+cp.name,page,glyphs,u16(orientation,8)*sx);
    }

    Glyph resolve(int code, Double variableSpace) throws IOException {
        var control=page.control();
        var entry=page.entries().get(code);
        int flags=entry==null ? control.defaultFlags() : entry.usageFlags();
        if ((flags & ~0x60)!=0) throw new IOException("Invalid or unsupported FOCA character: "+code);
        if (code==control.spaceCode() && (control.useFlags()&8)!=0)
            return new Glyph(null,(flags&0x20)!=0 ? 0 : variableSpace==null ? spaceAdvance : variableSpace);
        if (flags==0x60) return new Glyph(null,0);
        String id=entry==null ? control.defaultGlyphId() : entry.glyphId();
        var glyph=glyphs.get(id);
        if (glyph==null) throw new IOException("Missing FOCA glyph: "+id);
        return new Glyph((flags&0x40)!=0 ? null : glyph.mask(),(flags&0x20)!=0 ? 0 : glyph.advance());
    }

    /** Resolve an unscaled, single-section BCF/CFC/CFI/ECF alias. */
    public String alias(InputStream input) throws IOException {
        String alias=name(next(input,0xd3a88a),0);
        if (!java.util.Arrays.equals(next(input,0xd3a78a),new byte[]{25,1}))
            throw new IOException("Unsupported coded font control");
        byte[] b=next(input,0xd38c8a);
        if (b.length!=25 || !key.equals(name(b,0)+"/"+name(b,8)))
            throw new IOException("Mismatched coded font pair");
        for (int i=16;i<25;i++) if (b[i]!=0) throw new IOException("Unsupported coded font scaling or section");
        if (!alias.equals(name(next(input,0xd3a98a),0)) || input.read()!=-1)
            throw new IOException("Mismatched or trailing coded font data");
        return alias;
    }

    private static double scale(int units) throws IOException {
        if (units!=2400 && units!=3000) throw new IOException("Unsupported raster font units");
        return 720.0/units;
    }
    private static int u16(byte[] b,int i) { return Byte.toUnsignedInt(b[i])*256+Byte.toUnsignedInt(b[i+1]); }
    private static String name(byte[] b,int i) throws IOException {
        if (b.length<i+8) throw new IOException("Truncated FOCA name");
        String value=new String(b,i,8,NAMES).stripTrailing();
        if (value.isBlank() || value.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Invalid FOCA name");
        return value;
    }
    private static byte[] next(InputStream input,int id) throws IOException {
        var f=StructuredField.read(input);
        if (f==null || f.identifier()!=id || f.flags()!=0 || f.reserved()!=0)
            throw new IOException("Expected FOCA field "+Integer.toHexString(id));
        byte[] b=f.body();
        if (((id>>8 & 255)==0xa8 || (id>>8 & 255)==0xa9) && b.length!=8)
            throw new IOException("Unsupported FOCA envelope");
        return b;
    }
    private static final class CodePage implements AfpListener {
        private final FocaCodePageResource.Builder builder=new FocaCodePageResource.Builder();
        private String name;
        private FocaCodePageDescriptor descriptor;
        @Override public void field(StructuredField field) {
            try {
                if (field.flags()!=0 || field.reserved()!=0) throw new IOException("Unsupported FOCA header");
                byte[] b=field.body();
                switch(field.identifier()) {
                    case 0xd3a887 -> {
                        if (b.length!=8) throw new IOException("Unsupported code page envelope");
                        name=name(b,0);
                    }
                    case 0xd3a687 -> descriptor=FocaCodePageDescriptor.parse(b);
                    case 0xd3a787 -> builder.control(b);
                    case 0xd38c87 -> builder.index(b);
                    case 0xd3a987 -> {
                        if (b.length!=8 || !name.equals(name(b,0))) throw new IOException("Mismatched code page end");
                    }
                    default -> throw new IOException("Unexpected code page field");
                }
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }
}
