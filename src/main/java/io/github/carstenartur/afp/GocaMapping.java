package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import static io.github.carstenartur.afp.GocaReader.require;
import io.github.carstenartur.afp.model.GraphicsState;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel.*;
import java.io.IOException;
import java.util.List;

/** MO:DCA OBP and MGO. Clip in the oriented object area before applying GPS scaling. */
record GocaMapping(GraphicsState state,double sx,double sy) {
    private static int signed24(byte[] bytes,int i) {
        return (bytes[i]<<16)|u16(bytes,i+1);
    }

    private static int minutes(byte[] bytes,int i) throws IOException {
        int angle=u16(bytes,i);
        int degrees=angle>>>7, minutes=(angle>>>1)&63;
        require(degrees<360 && minutes<60 && (angle&1)==0);
        return degrees*60+minutes;
    }

    static GocaMapping resolve(PageGeometry page,ObjectAreaDescriptor area,byte[] pos,
                               int mapping,double w,double h) throws IOException {
        require(w>0 && h>0);
        double ux=720.0/area.xUnits(), uy=720.0/area.yUnits();
        double width=area.width()*ux, height=area.height()*uy;
        double x,y,angle=0,dx=0,dy=0;
        if (pos.length==8) {
            // Compact readAFP fixtures use object units for their placement.
            x=signed24(pos,2)*ux;
            y=signed24(pos,5)*uy;
        } else {
            require(pos.length==24 && pos[0]==1 && pos[1]==23 && pos[12]==0 &&
                    (pos[23]==0 || pos[23]==1) && u16(pos,19)==0);
            int a=minutes(pos,8), b=minutes(pos,10);
            boolean legacy=a==0 && b==0 && u16(pos,21)==0;
            require(legacy || (b==(a+5400)%21600 && u16(pos,21)==0x2d00));
            angle=a/60.0;
            x=signed24(pos,2)*page.inlineScale();
            y=signed24(pos,5)*page.baselineScale();
            dx=signed24(pos,13)*ux;
            dy=signed24(pos,16)*uy;
        }
        double sx=1,sy=1;
        switch (mapping) {
            case 0 -> require(Math.abs(w-width)<1e-6 && Math.abs(h-height)<1e-6 && dx==0 && dy==0);
            case 0x10 -> { } // position and trim
            case 0x20,0x30 -> {
                if (mapping==0x20) sx=sy=Math.min(width/w,height/h);
                dx=(width-w*sx)/2;
                dy=(height-h*sy)/2;
            }
            case 0x60 -> { sx=width/w; sy=height/h; dx=dy=0; }
            default -> throw new IOException("Unsupported GOCA mapping");
        }
        double l=Math.max(0,dx), t=Math.max(0,dy);
        double r=Math.max(l,Math.min(width,dx+w*sx)), bottom=Math.max(t,Math.min(height,dy+h*sy));
        var origin=new Transform(1,0,0,1,x,y).compose(Transform.rotation(angle,0,0));
        var state=GraphicsState.INITIAL.concatenate(origin)
                .clip(List.of(new Move(l,t),new To(r,t),new To(r,bottom),new To(l,bottom),new Close()))
                .concatenate(new Transform(sx,0,0,sy,dx,dy));
        return new GocaMapping(state,sx,sy);
    }
}
