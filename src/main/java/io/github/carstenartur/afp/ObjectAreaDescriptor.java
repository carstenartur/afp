package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.model.ObjectArea;

/** Strict triplet-based object area geometry subset. */
public record ObjectAreaDescriptor(int xUnits,int yUnits,int width,int height) {
    public static ObjectAreaDescriptor read(byte[] body) throws IOException {
        int x=0,y=0,w=0,h=0;
        boolean identifierSeen=false;
        for(int p=0;p<body.length;) {
            int n=Byte.toUnsignedInt(body[p]);
            if(n<2 || n>body.length-p) throw new IOException("Invalid OAD triplet length");
            switch(Byte.toUnsignedInt(body[p+1])) {
                case 0x43 -> {
                    if (n!=3 || identifierSeen || body[p+2]!=1)
                        throw new IOException("Unsupported object area identifier");
                    identifierSeen=true;
                }
                case 0x4b -> {
                    if(n!=8 || x!=0 || body[p+2]!=0 || body[p+3]!=0)
                        throw new IOException("Unsupported measurement units");
                    x=number(body,p+4,2); y=number(body,p+6,2);
                    if(x==0 || y==0) throw new IOException("Invalid measurement units");
                }
                case 0x4c -> {
                    if(n!=9 || w!=0 || body[p+2]!=2) throw new IOException("Unsupported object area size");
                    w=number(body,p+3,3); h=number(body,p+6,3);
                    if(w==0 || h==0) throw new IOException("Invalid object area size");
                }
                default -> throw new IOException("Unsupported OAD triplet");
            }
            p+=n;
        }
        if(x==0 || y==0 || w==0 || h==0) throw new IOException("Incomplete object area descriptor");
        return new ObjectAreaDescriptor(x,y,w,h);
    }
    public ObjectArea resolve(ObjectAreaPosition position) {
        return ObjectArea.fromUnits(position.x(),position.y(),width,height,xUnits,yUnits);
    }
    private static int number(byte[] b,int p,int n) {
        int value=0;
        for(int i=0;i<n;i++) value=value<<8 | Byte.toUnsignedInt(b[p+i]);
        return value;
    }
}
