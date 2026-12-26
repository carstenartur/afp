package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** OpenType GSUB default language, vertical single substitutions and extension wrappers. */
final class VerticalSubstitution {
    private final List<ByteBuffer> lookups=new ArrayList<>();

    private static int u(ByteBuffer t,int offset) { return Short.toUnsignedInt(t.getShort(offset)); }
    private static ByteBuffer at(ByteBuffer t,int offset) {
        return t.slice(offset,t.limit()-offset);
    }

    VerticalSubstitution(ByteBuffer table) throws IOException {
        if (table==null) return;
        var scripts=at(table,u(table,4));
        var features=at(table,u(table,6));
        var list=at(table,u(table,8));
        for (int tag:new int[]{0x44464c54,0x68616e69,0x6b616e61,0x6c61746e}) {
            for (int i=0;i<u(scripts,0);i++) {
                if (scripts.getInt(2+6*i)!=tag) continue;
                var script=at(scripts,u(scripts,6+6*i));
                if (u(script,0)==0) continue;
                var lang=at(script,u(script,0));
                int chosen=-1;
                for (int j=0;j<u(lang,4);j++) {
                    int index=u(lang,6+2*j);
                    if (index>=u(features,0)) throw new IOException("Invalid GSUB feature index");
                    int feature=features.getInt(2+6*index);
                    if (feature==0x76727432) { chosen=index; break; } // vrt2 supersedes vert
                    if (feature==0x76657274) chosen=index;
                }
                if (chosen<0) continue;
                var selected=at(features,u(features,6+6*chosen));
                if (u(selected,2)>256) throw new IOException("Too many vertical lookups");
                for (int j=0;j<u(selected,2);j++) {
                    int index=u(selected,4+2*j);
                    if (index>=u(list,0)) throw new IOException("Invalid GSUB lookup index");
                    lookups.add(at(list,u(list,2+2*index)));
                }
                return;
            }
        }
    }

    int apply(int glyph,int glyphCount) throws IOException {
        try {
            for (var lookup:lookups) {
                int type=u(lookup,0);
                if (type!=1 && type!=7) throw new IOException("Unsupported vertical lookup type");
                for (int j=0;j<u(lookup,4);j++) {
                    var sub=at(lookup,u(lookup,6+2*j));
                    if (type==7) {
                        if (u(sub,0)!=1 || u(sub,2)!=1) throw new IOException("Unsupported GSUB extension");
                        sub=at(sub,sub.getInt(4));
                    }
                    int pos=coverage(at(sub,u(sub,2)),glyph);
                    if (pos<0) continue;
                    if (u(sub,0)==1) glyph=(glyph+sub.getShort(4))&0xffff;
                    else if (u(sub,0)==2 && pos<u(sub,4)) glyph=u(sub,6+2*pos);
                    else throw new IOException("Invalid vertical substitution");
                    if (glyph==0 || glyph>=glyphCount) throw new IOException("Invalid vertical glyph");
                    break;
                }
            }
            return glyph;
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("Invalid GSUB offset",e);
        }
    }

    private static int coverage(ByteBuffer table,int glyph) throws IOException {
        int format=u(table,0);
        if (format!=1 && format!=2) throw new IOException("Invalid GSUB coverage");
        int lo=0,hi=u(table,2)-1;
        while (lo<=hi) {
            int mid=(lo+hi)>>>1, offset=4+mid*(format==1 ? 2 : 6);
            int start=u(table,offset), end=format==1 ? start : u(table,offset+2);
            if (glyph<start) hi=mid-1;
            else if (glyph>end) lo=mid+1;
            else return format==1 ? mid : u(table,offset+4)+glyph-start;
        }
        return -1;
    }
}
