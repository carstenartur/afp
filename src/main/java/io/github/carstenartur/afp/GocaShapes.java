package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.PageModel.*;
import java.util.ArrayList;
import java.util.List;

/** Shared path construction in oriented GPS coordinates, before object placement. */
final class GocaShapes {
    private GocaShapes() {}
    private static final double K=4.0/3*(Math.sqrt(2)-1);

    static Cubic corner(double x,double y,double cx,double cy,double ex,double ey) {
        return new Cubic(x+K*(cx-x),y+K*(cy-y),ex+K*(cx-ex),ey+K*(cy-ey),ex,ey);
    }

    static void box(List<Segment> path,double x,double y,double r,double b,double rx,double ry) {
        if (rx==0 || ry==0) {
            path.add(new Move(x,y));
            path.add(new To(r,y));
            path.add(new To(r,b));
            path.add(new To(x,b));
        } else {
            rx=Math.copySign(Math.min(rx,Math.abs(r-x)/2),r-x);
            ry=Math.copySign(Math.min(ry,Math.abs(b-y)/2),b-y);
            path.add(new Move(x+rx,y));
            path.add(new To(r-rx,y));
            path.add(corner(r-rx,y,r,y,r,y+ry));
            path.add(new To(r,b-ry));
            path.add(corner(r,b-ry,r,b,r-rx,b));
            path.add(new To(x+rx,b));
            path.add(corner(x+rx,b,x,b,x,b-ry));
            path.add(new To(x,y+ry));
            path.add(corner(x,y+ry,x,y,x+rx,y));
        }
        path.add(new Close());
    }

    static Path marker(int symbol,double x,double y,double w,double h,GocaColor color,double pen) {
        var path=new ArrayList<Segment>();
        double a=w/2,b=h/2;
        switch (symbol) {
            case 3,7 -> {
                path.add(new Move(x-a,y));
                path.add(new To(x,y-b));
                path.add(new To(x+a,y));
                path.add(new To(x,y+b));
                path.add(new Close());
            }
            case 4,8 -> box(path,x-a,y-b,x+a,y+b,0,0);
            case 9,10 -> box(path,x-a/2,y-b/2,x+a/2,y+b/2,a/2,b/2);
            default -> {
                if (symbol!=2 && symbol!=5) {
                    line(path,x,y,a,b);
                    line(path,x,y,a,-b);
                }
                if (symbol==5) {
                    line(path,x,y,a,b/2);
                    line(path,x,y,a,-b/2);
                }
                if (symbol==2 || symbol==6) line(path,x,y,a,0);
                if (symbol>=2) line(path,x,y,0,b);
            }
        }
        boolean solid=symbol>=7 && symbol<=9;
        return new Path(path,solid?color.argb():null,solid?null:color.argb(),pen,false,Stroke.DEFAULT,null,
                solid?color.cmyk():null,solid?null:color.cmyk());
    }

    private static void line(List<Segment> path,double x,double y,double a,double b) {
        path.add(new Move(x-a,y-b));
        path.add(new To(x+a,y+b));
    }
}
