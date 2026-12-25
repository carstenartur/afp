package io.github.carstenartur.afp;

import java.io.IOException;

/** Initial OAP repeating-group subset: signed offsets, default orthogonal orientation. */
public record ObjectAreaPosition(int x,int y) {
    public static ObjectAreaPosition read(byte[] body) throws IOException {
        if(body.length!=24 || Byte.toUnsignedInt(body[0])!=1 || Byte.toUnsignedInt(body[1])!=23)
            throw new IOException("Unsupported object area position group");
        // Preserve only the explicit offset subset; other placement attributes require interpretation.
        boolean standardIdentity = body[10]==0x2d && body[21]==0x2d;
        for(int i=8;i<body.length;i++) if(body[i]!=(standardIdentity && (i==10 || i==21)?0x2d:0))
            throw new IOException("Unsupported object area placement attributes");
        return new ObjectAreaPosition(signed24(body,2),signed24(body,5));
    }
    private static int signed24(byte[] b,int p) {
        int value=Byte.toUnsignedInt(b[p])<<16 | Byte.toUnsignedInt(b[p+1])<<8 | Byte.toUnsignedInt(b[p+2]);
        return (value<<8)>>8;
    }
}
