package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import static io.github.carstenartur.afp.GocaReader.require;
import java.io.IOException;

/** AFPC-0008-03 table 5. Preview assumes black ink and white medium. */
record GocaColor(int argb, Integer cmyk) {
    static final GocaColor BLACK = new GocaColor(0xff000000,null);
    private static final int[] TABLE={0,0xff,0xff0000,0xff00ff,0xff00,0xffff,0xffff00,
            0xffffff,0,0xaa,0xff8000,0xaa00aa,0x009200,0x0092aa,0xc4a020,0x838383,0x903000};

    static GocaColor indexed(int index) throws IOException {
        if (index==0xff07) index=8;
        else if (index==0xff08) index=7;
        else if (index>=0xff00 && index<=0xff06) index&=255;
        require(index>=0 && index<TABLE.length);
        return new GocaColor(0xff000000|TABLE[index],null);
    }

    static GocaColor process(byte[] b,int i,int n,boolean compact) throws IOException {
        require(n>=9);
        int space=u16(b,i);
        if (compact && n==9) require(space==1);
        else {
            require(n>=12 && u16(b,i+2)==0 && u16(b,i+4)==0);
            if (space==0x40) {
                require(n==12 && u16(b,i+6)==0x1000 && u16(b,i+8)==0);
                return indexed(u16(b,i+10));
            }
            if (space==8) {
                require(n==13 && u16(b,i+6)==0x0808 && u16(b,i+8)==0x0800);
                return new GocaColor(lab((b[i+10]&255)*100.0/255,b[i+11],b[i+12]),null);
            }
            if (space==4) {
                require(n==14 && u16(b,i+6)==0x0808 && u16(b,i+8)==0x0808);
                return channels(b,i+10,4);
            }
            require(space==1 && (n==13 || n==14 && b[i+13]==0));
            i+=4;
        }
        require(u16(b,i+2)==0x0808 && u16(b,i+4)==0x0800);
        return channels(b,i+6,3);
    }

    /** Use the same RGB fallback for flat colors and every gradient stop. */
    static GocaColor channels(byte[] b,int i,int count) {
        if (count==3) return new GocaColor(0xff000000 | u16(b,i)<<8 | (b[i+2]&255),null);
        int k=255-(b[i+3]&255);
        int screen=0xff000000 | component(b[i],k)<<16 | component(b[i+1],k)<<8 | component(b[i+2],k);
        return new GocaColor(screen,u16(b,i)<<16 | u16(b,i+2));
    }

    /** Uniform ink for a bilevel image. Coverage remains in its ARGB alpha channel. */
    int[] mask(int length) {
        if (cmyk==null) return null;
        int[] samples=new int[length];
        java.util.Arrays.fill(samples,cmyk);
        return samples;
    }

    // CIELAB with D50 reference white to sRGB via the D50-adapted XYZ matrix.
    private static int lab(double l,int a,int b) {
        double f=(l+16)/116;
        double x=.96422*xyz(f+a/500.0), y=xyz(f), z=.82521*xyz(f-b/200.0);
        return 0xff000000 | srgb(3.1338561*x-1.6168667*y-.4906146*z)<<16
                | srgb(-.9787684*x+1.9161415*y+.033454*z)<<8
                | srgb(.0719453*x-.2289914*y+1.4052427*z);
    }

    private static double xyz(double t) {
        return t>6.0/29 ? t*t*t : 108.0/841*(t-4.0/29);
    }

    private static int srgb(double v) {
        double encoded=v<=.0031308 ? 12.92*v : 1.055*Math.pow(v,1/2.4)-.055;
        return (int)Math.round(255*Math.max(0,Math.min(1,encoded)));
    }

    private static int component(byte ink,int k) {
        return ((255-(ink&255))*k+127)/255;
    }
}
