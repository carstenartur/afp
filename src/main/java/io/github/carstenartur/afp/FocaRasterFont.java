package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import io.github.carstenartur.afp.render.PageModel;

/** AFPC-0007-06, fixed-metric raster fonts with up to four orthogonal strikes. */
public final class FocaRasterFont implements FocaFace {
    private final String key;
    private final FocaCodePageResource page;
    private record Strike(Map<String,Glyph> glyphs,double space) {}
    private final Map<Integer,Strike> strikes;

    private FocaRasterFont(String key,FocaCodePageResource page,Map<Integer,Strike> strikes) {
        this.key=key;
        this.page=page;
        this.strikes=Map.copyOf(strikes);
    }

    public String key() { return key; }

    /** Caller retains ownership of both complete, standalone resource streams. */
    public static FocaRasterFont read(InputStream characterSet, InputStream codePage) throws IOException {
        return read(characterSet,page(codePage),null);
    }

    record NamedPage(String name,FocaCodePageResource resource) {}

    static NamedPage page(InputStream codePage) throws IOException {
        var cp = new CodePage();
        new AfpParser().parseCodePageResource(codePage, cp);
        var page = cp.builder.finish();
        cp.descriptor.validateCount(page);
        if (page.control().codeWidth()==1 && page.control().spaceSection()!=0
                && page.control().spaceSection()!=page.control().spaceCode() || (page.control().useFlags() & ~0x88)!=0)
            throw new IOException("Unsupported code page section or flags");

        return new NamedPage(cp.name,page);
    }

    static FocaRasterFont read(InputStream characterSet, NamedPage cp,
                               io.github.carstenartur.afp.model.DocumentBudget budget) throws IOException {
        var page=cp.resource();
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
        byte[] groups=next(characterSet,0xd3ae89);
        if (groups.length==0 || groups.length%26!=0 || groups.length>104
                || next(characterSet,0xd3ac89).length!=22*(groups.length/26))
            throw new IOException("Unsupported font orientation or position");
        int indices=1;
        for (int i=0;i<groups.length;i+=26)
            indices=Math.max(indices,1+(Byte.toUnsignedInt(groups[i+12])>>>5));
        if (indices>groups.length/26) throw new IOException("Invalid font index selector");
        byte[][] tables=new byte[indices][];
        for (int i=0;i<indices;i++) {
            byte[] index=next(characterSet,0xd38c89);
            if (index.length==0 || index.length%28!=0 || index.length>28*1000)
                throw new IOException("Invalid font index");
            tables[i]=index;
        }
        var data = new ByteArrayOutputStream();
        while (data.size()<count) {
            byte[] part = next(characterSet,0xd3ee89);
            if (part.length==0 || part.length>32759 || part.length>count-data.size())
                throw new IOException("Invalid font pattern length");
            data.write(part,0,part.length);
        }
        if (!name.equals(name(next(characterSet,0xd3a989),0)) || characterSet.read()!=-1)
            throw new IOException("Mismatched or trailing font data");
        byte[] bits = data.toByteArray();
        var strikes=new HashMap<Integer,Strike>();
        long pixels=0;
        for (int pos=0;pos<groups.length;pos+=26) {
            byte[] orientation=java.util.Arrays.copyOfRange(groups,pos,pos+26);
            int raw=u16(orientation,2);
            if (raw%0x2d00!=0 || raw>0x8700 || (orientation[12]&0x18)!=0)
                throw new IOException("Unsupported raster rotation or flags");
            int angle=raw/128;
            byte[] index=tables[Byte.toUnsignedInt(orientation[12])>>>5];
            var glyphs = new HashMap<String,Glyph>();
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
                    if (budget!=null) budget.reserveRaster(w,h);
                    int[] argb=new int[w*h];
                    for (int j=0;j<argb.length;j++)
                        if ((bits[start+j/8] & (0x80 >>> (j%8)))!=0) argb[j]=0xff000000;
                    mask=new PageModel.Image(left*sx,-top*sy,w*sx,h*sy,w,h,argb);
                }
                if (glyphs.putIfAbsent(name(index,i),new Glyph(mask,advance*sx))!=null)
                    throw new IOException("Duplicate font glyph");
            }
            if (strikes.put(angle,new Strike(Map.copyOf(glyphs),u16(orientation,8)*sx))!=null)
                throw new IOException("Duplicate raster orientation");
        }
        return new FocaRasterFont(name+"/"+cp.name,page,strikes);
    }

    @Override public FocaFace atRotation(int degrees) throws IOException {
        var strike=strikes.get(degrees);
        if (strike==null) throw new IOException("Missing raster orientation: "+degrees);
        return new FocaFace() {
            @Override public String unicode(int code) { return page.unicode(code); }
            @Override public boolean doubleByte() { return page.control().codeWidth()==2; }
            @Override public int[] codes(byte[] data) throws IOException { return page.codes(data); }
            @Override public Glyph resolve(int code,Double space) throws IOException {
                return FocaFace.lookup(page,strike.glyphs(),strike.space(),code,space);
            }
        };
    }

    @Override public String unicode(int code) { return page.unicode(code); }
    @Override public boolean doubleByte() { return page.control().codeWidth()==2; }
    @Override public int[] codes(byte[] data) throws IOException { return page.codes(data); }

    @Override public Glyph resolve(int code, Double variableSpace) throws IOException {
        return atRotation(0).resolve(code,variableSpace);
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
    static String name(byte[] b,int i) throws IOException {
        if (b.length<i+8) throw new IOException("Truncated FOCA name");
        String value=FocaNames.decode(b,i,8);
        if (value.isBlank() || value.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Invalid FOCA name");
        return value;
    }
    private static byte[] next(InputStream input,int id) throws IOException {
        var f=StructuredField.read(input);
        while ((id>>8 & 255)!=0xa8 && f!=null && f.identifier()==0xd3eeee)
            f=StructuredField.read(input);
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
                if (field.identifier()==0xd3eeee) return;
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
