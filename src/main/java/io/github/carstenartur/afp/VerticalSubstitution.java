package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** OpenType GSUB language selection and length-preserving vertical substitutions. */
final class VerticalSubstitution {
    private final List<ByteBuffer> lookups=new ArrayList<>();

    private static int u(ByteBuffer t,int offset) { return Short.toUnsignedInt(t.getShort(offset)); }
    private static ByteBuffer at(ByteBuffer t,int offset) {
        return t.slice(offset,t.limit()-offset);
    }

    private ByteBuffer list;

    VerticalSubstitution(ByteBuffer table) throws IOException { this(table,0,0,true); }

    VerticalSubstitution(ByteBuffer table,int scriptTag,int language,boolean vertical) throws IOException {
        if (table==null) return;
        try {
            var scripts=at(table,u(table,4));
            var features=at(table,u(table,6));
            list=at(table,u(table,8));
            int[] order=scriptTag==0 ? new int[]{0x44464c54,0x68616e69,0x6b616e61,0x6c61746e}
                    : new int[]{scriptTag,0x44464c54};
            for (int tag:order) {
                for (int i=0;i<u(scripts,0);i++) {
                    if (scripts.getInt(2+6*i)!=tag) continue;
                    var script=at(scripts,u(scripts,6+6*i));
                    int offset=u(script,0);
                    for (int j=0;j<u(script,2);j++)
                        if (script.getInt(4+6*j)==language) offset=u(script,8+6*j);
                    if (offset==0) continue;
                    var lang=at(script,offset);
                    int local=-1,vert=-1,vrt2=-1;
                    for (int j=0;j<u(lang,4);j++) {
                        int index=u(lang,6+2*j);
                        if (index>=u(features,0)) throw new IOException("Invalid GSUB feature index");
                        switch (features.getInt(2+6*index)) {
                            case 0x6c6f636c -> local=index;
                            case 0x76727432 -> vrt2=index;
                            case 0x76657274 -> vert=index;
                            default -> { }
                        }
                    }
                    if (language!=0) add(features,local);
                    if (vertical) add(features,vrt2>=0 ? vrt2 : vert);
                    if (!lookups.isEmpty() || scriptTag!=0) return;
                }
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("Invalid GSUB directory",e);
        }
    }

    private void add(ByteBuffer features,int feature) throws IOException {
        if (feature<0) return;
        var selected=at(features,u(features,6+6*feature));
        if (u(selected,2)>256) throw new IOException("Too many substitution lookups");
        for (int j=0;j<u(selected,2);j++) lookups.add(lookup(u(selected,4+2*j)));
    }

    private ByteBuffer lookup(int index) throws IOException {
        if (index>=u(list,0)) throw new IOException("Invalid GSUB lookup index");
        return at(list,u(list,2+2*index));
    }

    int apply(int glyph,int glyphCount) throws IOException {
        int[] run={glyph};
        var result=apply(run,glyphCount);
        if (result.length!=1) throw new IOException("Expected one glyph");
        return result[0];
    }

    int[] apply(int[] run,int glyphCount) throws IOException {
        try {
            var engine=new Engine(run,glyphCount);
            for (var lookup:lookups) {
                int type=u(lookup,0);
                if (type==7 && u(lookup,4)>0) type=u(lookup,u(lookup,6)+2);
                if (type==8) {
                    for (int i=engine.run.length-1;i>=0;i--) engine.match(lookup,i,0);
                } else {
                    for (int i=0;i<engine.run.length;) i+=Math.max(1,engine.match(lookup,i,0));
                }
            }
            return engine.run;
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IOException("Invalid GSUB offset",e);
        }
    }

    /** Nested actions address the updated glyph sequence. No implicit glyph skipping. */
    private final class Engine {
        int[] run;
        final int count;
        int remaining=1_000_000;
        Engine(int[] run,int count) { this.run=run; this.count=count; }
        void charge() throws IOException {
            if (--remaining<0) throw new IOException("GSUB work limit exceeded");
        }
        void replace(int i,int id) throws IOException {
            if (id<=0 || id>=count) throw new IOException("Invalid replacement glyph");
            run[i]=id;
        }
        void splice(int i,int consumed,int[] replacement) throws IOException {
            int length=run.length-consumed+replacement.length;
            if (length>65536 || (remaining-=length)<0) throw new IOException("GSUB expansion limit exceeded");
            int[] next=new int[length];
            System.arraycopy(run,0,next,0,i);
            System.arraycopy(run,i+consumed,next,i+replacement.length,run.length-i-consumed);
            run=next;
            for (int j=0;j<replacement.length;j++) replace(i+j,replacement[j]);
        }

        int match(ByteBuffer lookup,int i,int depth) throws IOException {
            if (depth>8 || u(lookup,2)!=0) throw new IOException("Unsupported GSUB flags or nesting");
            for (int j=0;j<u(lookup,4);j++) {
                charge();
                int type=u(lookup,0);
                var sub=at(lookup,u(lookup,6+2*j));
                if (type==7) {
                    if (u(sub,0)!=1) throw new IOException("Invalid GSUB extension");
                    type=u(sub,2);
                    sub=at(sub,sub.getInt(4));
                }
                if (type==5 || type==6) {
                    int consumed=context(sub,i,type==6,depth);
                    if (consumed!=0) return consumed;
                    continue;
                }
                int pos=coverage(at(sub,u(sub,2)),run[i]);
                if (pos<0) continue;
                if (type==1 && u(sub,0)==1) replace(i,(run[i]+sub.getShort(4))&65535);
                else if (type==1 && u(sub,0)==2 && pos<u(sub,4)) replace(i,u(sub,6+2*pos));
                else if (type==2 && u(sub,0)==1 && pos<u(sub,4)) {
                    var sequence=at(sub,u(sub,6+2*pos));
                    int n=u(sequence,0);
                    if (n==0 || n>remaining || n>(sequence.limit()-2)/2)
                        throw new IOException("Invalid GSUB sequence");
                    int[] ids=new int[n];
                    for (int k=0;k<n;k++) ids[k]=u(sequence,2+2*k);
                    splice(i,1,ids);
                    return n;
                } else if (type==4 && u(sub,0)==1 && pos<u(sub,4)) {
                    var set=at(sub,u(sub,6+2*pos));
                    for (int k=0;k<u(set,0);k++) {
                        charge();
                        var ligature=at(set,u(set,2+2*k));
                        int n=u(ligature,2);
                        if (n<2) throw new IOException("Invalid ligature length");
                        if (sequence(ligature,4,n-1,i+1,1,null,1)<0) continue;
                        splice(i,n,new int[]{u(ligature,0)});
                        return 1;
                    }
                    continue;
                }
                else if (type==8 && u(sub,0)==1) {
                    int p=pattern(sub,4,i-1,-1,null,3);
                    if (p<0) continue;
                    p=pattern(sub,p,i+1,1,null,3);
                    if (p<0) continue;
                    if (pos>=u(sub,p)) throw new IOException("Invalid reverse coverage");
                    replace(i,u(sub,p+2+2*pos));
                } else throw new IOException("Unsupported GSUB substitution");
                return 1;
            }
            return 0;
        }

        int pattern(ByteBuffer rule,int p,int i,int step,ByteBuffer classes,int format) throws IOException {
            int n=u(rule,p);
            return sequence(rule,p+2,n,i,step,classes,format);
        }

        int sequence(ByteBuffer rule,int p,int n,int i,int step,ByteBuffer classes,int format) throws IOException {
            for (int k=0;k<n;k++,i+=step,p+=2) {
                charge();
                if (i<0 || i>=run.length) return -1;
                int value=u(rule,p);
                if (format==3 ? coverage(at(rule,value),run[i])<0
                        : value!=(format==1 ? run[i] : classId(classes,run[i]))) return -1;
            }
            return p;
        }

        int context(ByteBuffer sub,int i,boolean chained,int depth) throws IOException {
            int format=u(sub,0);
            if (format==3) return rule(sub,i,chained,depth,format,null,null,null);
            if (format!=1 && format!=2) throw new IOException("Invalid context format");
            int key=coverage(at(sub,u(sub,2)),run[i]);
            if (key<0) return 0;
            ByteBuffer back=null,input=null,ahead=null;
            int p=4;
            if (format==2) {
                if (chained) { back=at(sub,u(sub,p)); p+=2; }
                input=at(sub,u(sub,p)); p+=2;
                if (chained) { ahead=at(sub,u(sub,p)); p+=2; }
                key=classId(input,run[i]);
            }
            if (key>=u(sub,p)) return 0;
            int offset=u(sub,p+2+2*key);
            if (offset==0) return 0;
            var set=at(sub,offset);
            for (int r=0;r<u(set,0);r++) {
                charge();
                int size=rule(at(set,u(set,2+2*r)),i,chained,depth,format,back,input,ahead);
                if (size>0) return size;
            }
            return 0;
        }

        int rule(ByteBuffer rule,int i,boolean chained,int depth,int format,
                 ByteBuffer back,ByteBuffer input,ByteBuffer ahead) throws IOException {
            int p=format==3 ? 2 : 0;
            if (chained) p=pattern(rule,p,i-1,-1,back,format);
            if (p<0) return 0;
            int n=u(rule,p),actions=0;
            if (n==0) throw new IOException("Empty context");
            p+=2;
            if (!chained) { actions=u(rule,p); p+=2; }
            int skip=format==3 ? 0 : 1;
            p=sequence(rule,p,n-skip,i+skip,1,input,format);
            if (p<0) return 0;
            if (chained) {
                p=pattern(rule,p,i+n,1,ahead,format);
                if (p<0) return 0;
                actions=u(rule,p); p+=2;
            }
            for (int j=0;j<actions;j++,p+=4) {
                charge();
                int index=u(rule,p);
                if (index>=n) throw new IOException("Invalid contextual glyph index");
                int before=run.length;
                int produced=match(lookup(u(rule,p+2)),i+index,depth+1);
                int change=run.length-before;
                if (index+produced-change>n) throw new IOException("GSUB action exceeds context");
                n+=change;
            }
            return n;
        }
    }

    private static int classId(ByteBuffer t,int glyph) throws IOException {
        if (u(t,0)==1) {
            int i=glyph-u(t,2);
            return i<0 || i>=u(t,4) ? 0 : u(t,6+2*i);
        }
        if (u(t,0)!=2) throw new IOException("Invalid glyph class definition");
        int lo=0,hi=u(t,2)-1;
        while (lo<=hi) {
            int m=(lo+hi)>>>1,p=4+6*m;
            if (glyph<u(t,p)) hi=m-1;
            else if (glyph>u(t,p+2)) lo=m+1;
            else return u(t,p+4);
        }
        return 0;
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
