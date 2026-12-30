package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import static io.github.carstenartur.afp.GocaReader.require;
import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel.*;
import java.io.IOException;
import java.util.List;

/** GOCA character precision using the cell positioning method and a supplied device font. */
final class GocaText {
    interface Decoder {
        Run decode(int id,byte[] data,int offset,int length) throws IOException;
    }
    record Run(String text,String family,double size,double advance) {}

    private int font, direction=1, angle;
    private double width,height;
    private boolean cell;
    private final GocaDefaults defaults;

    GocaText(GocaDefaults defaults,double scale) {
        this.defaults=defaults;
        font=defaults.font;
        direction=defaults.direction;
        angle=defaults.angle;
        cell=defaults.explicitCell;
        width=defaults.charWidth*scale;
        height=defaults.charHeight*scale;
    }

    static int angle(int a,int b,int fallback) throws IOException {
        require(a==0 || b==0);
        return a<0 ? 180 : b>0 ? -90 : b<0 ? 90 : a>0 ? 0 : fallback;
    }

    void attribute(int op,int n) throws IOException {
        switch (op) {
            case 0x38 -> font=n==0 ? defaults.font : n==255 ? 0 : n;
            case 0x39 -> require(n<=2); // same placement policy for string and character precision
            case 0x3a -> { require(n<=4); direction=n==0 ? defaults.direction : n; }
            default -> throw new IOException("Unknown character attribute");
        }
    }

    void geometry(int op,byte[] data,int i,int n,double scale) throws IOException {
        require(n==4 || op==0x33 && n==8);
        int a=(short)u16(data,i), b=(short)u16(data,i+2);
        if (op==0x33) {
            cell=true;
            width=scale*(a+(n==8 ? u16(data,i+4)/65536.0 : 0));
            height=scale*(b+(n==8 ? u16(data,i+6)/65536.0 : 0));
        } else if (op==0x34) {
            angle=angle(a,b,defaults.angle);
        } // GSCH is a No-Op in AFP GOCA.
    }

    void draw(Run run,GocaColor color,double x,double y,GraphicsState state,List<Mark> output,
              DocumentBudget budget) throws IOException {
        double w=cell ? width : run.advance(), h=cell ? height : run.size();
        if (w==0 || h==0) return;
        var local=state.concatenate(new Transform(1,0,0,1,x,y))
                .concatenate(Transform.rotation(angle,0,0))
                .concatenate(new Transform(w/run.advance(),0,0,h/run.size(),0,0));
        double dx=direction==1 ? run.advance() : direction==3 ? -run.advance() : 0;
        double dy=direction==2 ? run.size() : direction==4 ? -run.size() : 0;
        double px=direction==3 ? dx : 0, py=direction==2 ? dy : 0;
        String text=run.text();
        budget.reserveOutlineSegments(text.length()*6);
        for (int i=0;i<text.length();) {
            int cp=text.codePointAt(i);
            require(cp>=32 && cp!=0xffff && cp!=0xfffe && (cp<0xd800 || cp>0xdfff));
            int next=i+Character.charCount(cp);
            output.add(new Positioned(new Text(px,py,text.substring(i,next),run.family(),run.size(),color.argb(),true,color.cmyk()),local));
            px+=dx; py+=dy;
            i=next;
        }
    }

    int font() { return font; }
}
