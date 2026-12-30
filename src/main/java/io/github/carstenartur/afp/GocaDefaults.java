package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import static io.github.carstenartur.afp.GocaReader.require;
import io.github.carstenartur.afp.render.PageModel.Cap;
import io.github.carstenartur.afp.render.PageModel.Join;
import java.io.IOException;

/** Descriptor defaults are scoped to a graphics object, not shared between pages. */
final class GocaDefaults {
    GocaColor color=GocaColor.BLACK;
    int type, width=1, symbol=1;
    Cap cap=Cap.ROUND;
    Join join=Join.ROUND;
    int cellX,cellY;
    int font,direction=1,angle,charWidth,charHeight;
    boolean explicitCell;
    int pattern=16,referenceX,referenceY;
    final int[] arc={1,1,0,0};
    double normal;

    static Cap cap(int n) throws IOException {
        require(n<=3);
        return n==1 ? Cap.BUTT : n==2 ? Cap.SQUARE : Cap.ROUND;
    }

    static Join join(int n) throws IOException {
        require(n<=3);
        return n==1 ? Join.BEVEL : n==3 ? Join.MITER : Join.ROUND;
    }

    static int pattern(int n) throws IOException {
        require(n<=16 || n==64);
        return n==0 ? 16 : n;
    }

    void read(byte[] b,int i,int end) throws IOException {
        require(end-i>=6);
        int set=b[i+2]&255, mask=u16(b,i+3), flag=b[i+5]&255;
        require(flag==15 || flag==143);
        i+=6;
        for (int bit=0;bit<16;bit++) {
            if ((mask&(0x8000>>>bit))==0) continue;
            int key=set*16+bit;
            int length=switch (key) {
                case 0,0xb0,0xb1,0xb2,0xb3,0x110 -> 2;
                case 0x20,0x21,0x25,0x31,0x4b -> 4;
                case 0x102 -> end-i;
                default -> 1;
            };
            int n=0;
            if (flag==143) {
                require(i+length<=end);
                if (key==0x102) require(length>=12 && length<=14);
                n=length==1 ? b[i]&255 : u16(b,i);
            }
            switch (key) {
                case 0 -> color=GocaColor.indexed(n);
                case 2,0x100 -> require(n==0 || n==2);
                case 3,0x101 -> require(n==0 || n==5);
                case 0x10 -> { require(n<=8); type=n; }
                case 0x11 -> width=Math.max(1,n);
                case 0x12 -> cap=cap(n);
                case 0x13 -> join=join(n);
                case 0x20 -> angle=flag==15 ? 0 : GocaText.angle((short)n,(short)u16(b,i+2),0);
                case 0x21 -> {
                    explicitCell=flag==143;
                    charWidth=(short)n;
                    charHeight=explicitCell ? (short)u16(b,i+2) : 0;
                }
                case 0x22 -> { require(n<=4); direction=Math.max(1,n); }
                case 0x23 -> require(n<=2);
                case 0x24 -> font=n==255 ? 0 : n;
                case 0x25 -> { } // shear ignored in AFP
                case 0x31 -> {
                    cellX=Math.abs((short)n);
                    cellY=flag==15 ? 0 : Math.abs((short)u16(b,i+2));
                }
                case 0x33 -> require(n<=2);
                case 0x34,0x44 -> require(n==0);
                case 0x37 -> { require(n<=10 || n==64); symbol=n==0 ? 1 : n; }
                case 0x47 -> pattern=pattern(n);
                case 0x4b -> {
                    referenceX=(short)n;
                    referenceY=flag==15 ? 0 : (short)u16(b,i+2);
                }
                case 0xb0,0xb1,0xb2,0xb3 -> arc[bit]=flag==15 ? (bit<2 ? 1 : 0) : (short)n;
                case 0x102 -> color=flag==15 ? GocaColor.BLACK : GocaColor.process(b,i,length,false);
                case 0x110 -> normal=n/20.0;
                default -> throw new IOException("Unsupported GOCA default attribute");
            }
            if (flag==143) i+=length;
        }
        require(i==end);
    }
}
