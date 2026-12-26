package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Table offsets in an sfnt collection are relative to the beginning of the file. */
final class VerticalMetrics {
    record Placement(double advance,double originY) {}
    private final ByteBuffer metrics,origins;
    private final Set<String> names;
    Set<String> names() { return names; }

    static Set<String> fullNames(ByteBuffer table) throws IOException {
        if (table==null) return Set.of();
        var result=new HashSet<String>();
        int strings=u16(table,4);
        for (int i=0;i<u16(table,2);i++) {
            int p=6+12*i, platform=u16(table,p),encoding=u16(table,p+2);
            if (u16(table,p+6)!=4 || !(platform==0 || platform==3 && (encoding==0 || encoding==1 || encoding==10)))
                continue;
            int length=u16(table,p+8);
            if (length==0 || length>1024) continue;
            var bytes=table.slice(strings+u16(table,p+10),length);
            var name=StandardCharsets.UTF_16BE.newDecoder().decode(bytes).toString();
            if (!name.isBlank()) result.add(name);
        }
        return Set.copyOf(result);
    }

    private final ByteBuffer gsub;
    private final VerticalSubstitution substitutions;
    int[] substitute(int[] ids,OpenTypeLanguage language,boolean vertical) throws IOException {
        if (language.language()!=0)
            return new VerticalSubstitution(gsub,language.script(),language.language(),vertical).apply(ids,glyphs);
        return vertical ? substitutions.apply(ids,glyphs) : ids;
    }
    int verticalGlyph(int id) throws IOException { return substitutions.apply(id,glyphs); }
    private final int units,count,glyphs;

    static VerticalMetrics read(byte[] data,int member) throws IOException {
        try {
            var file=ByteBuffer.wrap(data);
            int start=file.getInt()==0x74746366 ? file.getInt(12+4*member) : 0;
            int tables=Short.toUnsignedInt(file.getShort(start+4));
            Map<String,ByteBuffer> directory=new HashMap<>();
            for (int i=0;i<tables;i++) {
                int pos=start+12+16*i;
                String tag=new String(data,pos,4,StandardCharsets.US_ASCII);
                if (directory.put(tag,file.slice(file.getInt(pos+8),file.getInt(pos+12)))!=null)
                    throw new IOException("Duplicate sfnt table");
            }
            return new VerticalMetrics(directory,data,member);
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("Invalid sfnt table bounds",e);
        }
    }

    private static int u16(ByteBuffer b,int pos) { return Short.toUnsignedInt(b.getShort(pos)); }

    private final byte[] sfnt;
    private final BitmapStrikes strikes;
    BitmapStrikes strikes() { return strikes; }
    private final boolean colorLayers;
    boolean colorLayers() { return colorLayers; }
    private final int faceIndex;
    byte[] sfnt() { return sfnt; }
    int faceIndex() { return faceIndex; }

    private VerticalMetrics(Map<String,ByteBuffer> tables,byte[] data,int member) throws IOException {
        sfnt=data;
        faceIndex=member;
        colorLayers=tables.containsKey("COLR") || tables.containsKey("SVG ")
                || tables.containsKey("sbix") || tables.containsKey("CBDT") || tables.containsKey("EBDT");
        if (!tables.containsKey("head") || !tables.containsKey("maxp")) throw new IOException("Missing font header");
        units=u16(tables.get("head"),18);
        glyphs=u16(tables.get("maxp"),4);
        strikes=new BitmapStrikes(tables,glyphs);
        names=fullNames(tables.get("name"));
        gsub=tables.get("GSUB");
        substitutions=new VerticalSubstitution(gsub);
        metrics=tables.get("vmtx");
        origins=tables.get("VORG");
        var header=tables.get("vhea");
        count=header==null ? 0 : u16(header,34);
        if (units<16 || units>16384 || (header==null)!=(metrics==null)
                || metrics!=null && (count<1 || count>glyphs || metrics.limit()<2*(count+glyphs)))
            throw new IOException("Invalid vertical metrics");
        if (origins!=null && (origins.getInt(0)!=0x10000 || origins.limit()<8+4*u16(origins,6)))
            throw new IOException("Invalid vertical origins");
    }

    Placement placement(int id,double size,double top) throws IOException {
        if (metrics==null || id<0 || id>=glyphs) throw new IOException("Missing vertical glyph metrics");
        double scale=size/units;
        int advance=u16(metrics,4*Math.min(id,count-1));
        int bearing=metrics.getShort(id<count ? 4*id+2 : 4*count+2*(id-count));
        if (origins==null) return new Placement(advance*scale,bearing*scale-top);
        int y=origins.getShort(4);
        int lo=0,hi=u16(origins,6)-1;
        while (lo<=hi) {
            int mid=(lo+hi)>>>1;
            int index=u16(origins,8+4*mid);
            if (index==id) { y=origins.getShort(10+4*mid); break; }
            if (index<id) lo=mid+1; else hi=mid-1;
        }
        return new Placement(advance*scale,y*scale);
    }
}
