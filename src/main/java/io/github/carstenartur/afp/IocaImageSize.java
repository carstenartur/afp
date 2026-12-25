package io.github.carstenartur.afp;

import java.io.IOException;

/** Initial image-size parameter subset with explicit ten-inch units. */
public record IocaImageSize(int xUnits,int yUnits,int width,int height) {
    public static IocaImageSize read(byte[] body) throws IOException {
        if(body.length!=9 || body[0]!=0) throw new IOException("Unsupported IOCA image size");
        int x=u16(body,1),y=u16(body,3),w=u16(body,5),h=u16(body,7);
        if(x==0 || y==0 || w==0 || h==0) throw new IOException("Invalid IOCA image size");
        return new IocaImageSize(x,y,w,h);
    }
    public double pointWidth() { return 720.0*width/xUnits; }
    public double pointHeight() { return 720.0*height/yUnits; }
    private static int u16(byte[] b,int p) { return Byte.toUnsignedInt(b[p])*256+Byte.toUnsignedInt(b[p+1]); }
}
