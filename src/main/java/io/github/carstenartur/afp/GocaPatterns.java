package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import static io.github.carstenartur.afp.GocaReader.require;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel.*;
import io.github.carstenartur.afp.model.Transform;
import java.util.ArrayList;
import java.io.IOException;
import java.util.HashMap;

/** Segment-local pattern dictionary. Standard densities and hatch pitch are device choices. */
final class GocaPatterns {
    private final HashMap<Integer,Fill> custom=new HashMap<>();
    private int set,symbol;
    private double x,y;
    private final double scale;
    private final DocumentBudget budget;

    GocaPatterns(double scale,DocumentBudget budget,int symbol) {
        this.scale=scale;
        this.budget=budget;
        this.symbol=symbol;
    }

    void select(int value) throws IOException {
        require(value<=253);
        set=value;
    }

    void symbol(int value) throws IOException {
        require(set!=0 || value<=16 || value==64);
        symbol=value;
    }

    void origin(double x,double y) { this.x=x; this.y=y; }
    boolean visible() { return set!=0 || symbol!=15 && symbol!=64; }

    void define(int key,Fill image) throws IOException {
        require(custom.putIfAbsent(key,image)==null);
    }

    void delete(byte[] b,int i,int n) throws IOException {
        require((n==3 || n==4) && u16(b,i)==0);
        int group=b[i+2]&255;
        require(group>=1 && group<=253);
        if (n==3) custom.keySet().removeIf(k->k>>>8==group);
        else {
            require(b[i+3]!=0);
            custom.remove(u16(b,i+2));
        }
    }

    void gradient(byte[] b,int i,int end,boolean radial,double left,double top,int p,int q,int r,int s)
            throws IOException {
        int base=radial ? 35 : 31;
        require(end-i>=base && (end-i-base)%5==0 && u16(b,i)==0);
        int key=u16(b,i+2);
        require(key>=256 && key<0xfe00 && (key&255)!=0);
        double x0=left+scale*(short)u16(b,i+4), y0=top-scale*(short)u16(b,i+6);
        Transform matrix;
        if (radial) {
            // Concentric point-to-ellipse gradients, with the current GSAP axes.
            require(u16(b,i+8)==0 && u16(b,i+4)==u16(b,i+10) && u16(b,i+6)==u16(b,i+12));
            double k=scale*u16(b,i+14)/256;
            require(k>0 && (long)p*q!=(long)r*s);
            matrix=new Transform(k*p,-k*s,k*r,-k*q,x0,y0);
            i+=16;
        } else {
            double dx=left+scale*(short)u16(b,i+8)-x0,dy=top-scale*(short)u16(b,i+10)-y0;
            require(dx!=0 || dy!=0);
            matrix=new Transform(dx,dy,-dy,dx,x0,y0);
            i+=12;
        }
        require(b[i]==13 && u16(b,i+1)==1 && b[i+17]==b[i+18]);
        var spread=switch (b[i+17]) {
            case 1 -> Spread.PAD;
            case 2 -> Spread.REPEAT;
            case 3 -> Spread.REFLECT;
            default -> throw new IOException("Unsupported GOCA gradient spread");
        };
        var stops=new ArrayList<Stop>();
        stops.add(new Stop(0,GocaColor.process(b,i+1,13,false)));
        int last=rgb(b,i+14);
        for (i+=19;i<end;i+=5) {
            double offset=u16(b,i)/10000.0;
            require(offset>stops.getLast().offset() && offset<1);
            stops.add(new Stop(offset,rgb(b,i+2)));
        }
        stops.add(new Stop(1,last));
        define(key,new Gradient(radial,matrix,spread,stops));
    }

    private static int rgb(byte[] b,int i) { return 0xff000000|u16(b,i)<<8|(b[i+2]&255); }

    Fill tile(int color) throws IOException {
        if (set!=0) {
            var fill=custom.get(set*256+symbol);
            if (fill instanceof Gradient gradient) {
                budget.reserveOutlineSegments(gradient.stops().size());
                return gradient;
            }
            var template=(Image)fill;
            require(template!=null);
            int w=template.pixelWidth(),h=template.pixelHeight();
            budget.reserveRaster(w,h);
            var pixels=template.argb();
            for (int i=0;i<pixels.length;i++) if (pixels[i]!=0) pixels[i]=color;
            return new Image(x,y,w*scale,h*scale,w,h,pixels);
        }
        if (symbol==16 || symbol==0) return null;
        budget.reserveRaster(8,8);
        int[] pixels=new int[64];
        for (int j=0;j<8;j++) for (int i=0;i<8;i++) {
            boolean ink=switch (symbol) {
                case 9 -> i==0;
                case 10 -> j==0;
                case 11 -> (i+j)%4==0;
                case 12 -> (i+j)%8==0;
                case 13 -> (i-j)%4==0;
                case 14 -> i==j;
                default -> ((i*3+j*5)&7)<9-symbol && (j&1)==0;
            };
            if (ink) pixels[8*j+i]=color;
        }
        return new Image(0,0,8*scale,8*scale,8,8,pixels);
    }
}
