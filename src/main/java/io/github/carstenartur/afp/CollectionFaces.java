package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Resolve a named TTC/OTC member and relocate its shared tables for browser FontFace. */
final class CollectionFaces {
    private final ByteBuffer file;
    private final List<Integer> faces=new ArrayList<>();

    private int u16(int p) { return Short.toUnsignedInt(file.getShort(p)); }
    private int offset(int p,int length) throws IOException {
        int start=file.getInt(p);
        if (start<0 || length<0 || start>file.limit()-length) throw new IOException("Invalid collection offset");
        return start;
    }

    CollectionFaces(byte[] bytes) throws IOException {
        file=ByteBuffer.wrap(bytes);
        if (bytes.length<12 || file.getInt(0)!=0x74746366 || file.getInt(4)!=0x10000 && file.getInt(4)!=0x20000)
            throw new IOException("Invalid collection signature");
        int count=file.getInt(8);
        if (count<1 || count>128 || bytes.length<12+4*count) throw new IOException("Invalid collection size");
        for (int i=0;i<count;i++) {
            int face=offset(12+4*i,12);
            int tables=u16(face+4);
            if (tables<1 || tables>256 || face+12+16*tables>bytes.length)
                throw new IOException("Invalid member directory");
            faces.add(face);
        }
    }

    private int match(int face,String name) throws IOException {
        int score=0;
        for (int i=0;i<u16(face+4);i++) {
            int p=face+12+16*i;
            if (file.getInt(p)!=0x6e616d65) continue;
            int length=file.getInt(p+12),base=offset(p+8,length);
            if (length<6) throw new IOException("Invalid name table");
            int count=u16(base+2),strings=u16(base+4);
            if (count>4096 || 6+12*count>length) throw new IOException("Invalid member names");
            for (int j=0;j<count;j++) {
                int record=base+6+12*j,platform=u16(record),kind=u16(record+6);
                if (platform!=0 && platform!=3 || kind!=1 && kind!=4 && kind!=6 && kind!=16) continue;
                int n=u16(record+8),start=strings+u16(record+10);
                if (start+n>length || (n&1)!=0 || n>1024) continue;
                String value=new String(file.array(),base+start,n,StandardCharsets.UTF_16BE);
                if (value.equalsIgnoreCase(name)) score=Math.max(score,kind==6?3:kind==4?2:1);
            }
        }
        return score;
    }

    byte[] extract(String name,int limit) throws IOException {
        int best=0,face=-1;
        for (int entry:faces) {
            int score=match(entry,name);
            if (score>best) { best=score; face=entry; }
            else if (score==best) face=-1;
        }
        if (face<0) throw new IOException("Missing or ambiguous collection member: "+name);
        int tables=u16(face+4),directory=12+16*tables,size=directory;
        for (int i=0;i<tables;i++) {
            int p=face+12+16*i,n=file.getInt(p+12);
            offset(p+8,n);
            if (n>limit-size) throw new IOException("Collection expansion limit");
            size+=(n+3)&~3;
        }
        if (size>limit) throw new IOException("Collection expansion limit");
        var result=ByteBuffer.allocate(size);
        result.put(file.array(),face,directory);
        int head=-1;
        for (int i=0;i<tables;i++) {
            int p=12+16*i,n=file.getInt(face+p+12);
            if (file.getInt(face+p)==0x68656164 && n>=12) head=result.position();
            result.putInt(p+8,result.position());
            result.put(file.array(),file.getInt(face+p+8),n);
            result.position((result.position()+3)&~3);
        }
        if (head<0) throw new IOException("Missing collection head");
        result.putInt(head+8,0);
        int sum=0;
        for (int i=0;i<size;i+=4) sum+=result.getInt(i);
        result.putInt(head+8,0xb1b0afba-sum);
        return result.array();
    }
}
