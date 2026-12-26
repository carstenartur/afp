package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** A complete PTOCA GLC chain. Positions are relative to the original presentation point. */
public record GlyphChain(int advance,String oid,String fontName,List<Placement> placements,String metadata) {
    public record Placement(int glyph,int inline,int offset) {}
    public GlyphChain { placements=List.copyOf(placements); }

    private static int u(ByteBuffer b) { return Short.toUnsignedInt(b.getShort()); }
    private static int octet(ByteBuffer b) { return Byte.toUnsignedInt(b.get()); }

    private static int[] values(ByteBuffer b,int type,int count) throws IOException {
        int n=octet(b);
        if (octet(b)!=type || n<4 || (n&1)!=0 || n-2>b.remaining() || count>=0 && n!=4+count*2)
            throw new IOException("Invalid glyph group or count");
        b.getShort();
        int[] values=new int[(n-4)/2];
        for (int i=0;i<values.length;i++) values[i]=u(b);
        return values;
    }

    static int read(byte[] payload,int start,PtocaReader.Listener listener) throws IOException {
        var b=ByteBuffer.wrap(payload);
        b.position(start);
        try {
            int length=octet(b);
            if (octet(b)!=0x6d || length<10) throw new IOException("Invalid GLC header");
            int advance=b.getShort(), oidSize=octet(b), nameSize=octet(b);
            b.getInt();
            if (length!=10+oidSize+nameSize || (nameSize&1)!=0 || oidSize==0 && nameSize!=0)
                throw new IOException("Invalid GLC font reference");
            String oid=null,name=null,metadata=null;
            if (oidSize!=0) {
                byte[] bytes=new byte[oidSize];
                b.get(bytes);
                if (oidSize<13 || oidSize>129 || bytes[0]!=6 || bytes[1]!=oidSize-2)
                    throw new IOException("Invalid GLC object identifier");
                var hex=new StringBuilder(2*bytes.length);
                for (byte value:bytes) {
                    hex.append(Character.forDigit((value>>>4)&15,16));
                    hex.append(Character.forDigit(value&15,16));
                }
                oid=hex.toString();
                if (nameSize!=0) name=decode(b,nameSize);
            }
            var placements=new ArrayList<Placement>();
            while (true) {
                int[] ids=values(b,0x8b,-1);
                int type=Byte.toUnsignedInt(b.get(b.position()+1));
                if ((type&0xfe)!=0x8c) throw new IOException("Missing GAR");
                int[] advances=values(b,type,ids.length);
                int[] offsets=new int[ids.length];
                if (type==0x8d && (b.get(b.position()+1)&0xfe)==0x8e) {
                    type=Byte.toUnsignedInt(b.get(b.position()+1));
                    offsets=values(b,type,ids.length);
                }
                for (int i=0;i<ids.length;i++) placements.add(new Placement(ids[i],advances[i],(short)offsets[i]));
                if ((type&1)==0) break;
                if (b.get(b.position()+1)==0x6a) {
                    if (octet(b)!=16 || octet(b)!=0x6a || octet(b)!=1) throw new IOException("Invalid metadata UCT");
                    b.get();
                    int size=u(b);
                    if (size>32767) throw new IOException("Invalid metadata length");
                    b.getLong();
                    b.getShort();
                    metadata=decode(b,size);
                    break;
                }
            }
            listener.glyphChain(new GlyphChain(advance,oid,name,placements,metadata));
            return b.position();
        } catch (java.nio.BufferUnderflowException | IndexOutOfBoundsException e) {
            throw new IOException("Truncated GLC chain",e);
        }
    }

    private static String decode(ByteBuffer b,int length) throws IOException {
        byte[] bytes=new byte[length];
        b.get(bytes);
        return StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }
}
