package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;
import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;

/** GOCA absolute, unrotated, one-to-one GPS windows. Coordinates increase upwards. */
final class GocaReader {
    private final DocumentBudget budget;
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private ObjectAreaDescriptor area;
    private ObjectAreaPosition origin;
    private GraphicsState state;
    private boolean compact;
    private byte[] name;
    private double scale, left, top;

    GocaReader(DocumentBudget budget) { this.budget = budget; }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Malformed or unsupported GOCA object");
    }

    private static int signed(byte[] bytes, int i) { return (short)u16(bytes,i); }
    private static int u24(byte[] bytes, int i) { return ((bytes[i]&255)<<16) | u16(bytes,i+1); }

    void field(StructuredField field) throws IOException {
        byte[] b = field.body();
        switch (field.identifier()) {
            case 0xd3a8bb -> {
                require(b.length==0 || b.length==8);
                name=b;
            }
            case 0xd3a9bb -> require(b.length==0 || Arrays.equals(name,b));
            case 0xd3a8c7, 0xd3a9c7 -> { }
            case 0xd3a66b -> {
                // Compact OBD/OBP and short RGB orders are used by readAFP's examples.
                compact = b.length==15 && u16(b,0)==0x064b && u16(b,6)==0x094c && b[8]==0;
                area = compact ? new ObjectAreaDescriptor(u16(b,2),u16(b,4),u24(b,9),u24(b,12))
                        : ObjectAreaDescriptor.read(b);
                require(area.xUnits()>0 && area.yUnits()>0 && area.width()>0 && area.height()>0);
            }
            case 0xd3ac6b -> {
                if (compact) {
                    require(b.length==8 && u16(b,0)==6);
                    origin = new ObjectAreaPosition((b[2]<<16)|u16(b,3),(b[5]<<16)|u16(b,6));
                } else {
                    if (b.length==24 && b[23]==1) b[23]=0;
                    origin = ObjectAreaPosition.read(b);
                }
            }
            case 0xd3abbb -> require(Arrays.equals(b,new byte[]{0,5,3,4,0}));
            case 0xd3a6bb -> window(b);
            case 0xd3eebb -> {
                budget.reserveEncodedBytes(b.length);
                require(data.size()+b.length<=4_000_000);
                data.write(b,0,b.length);
            }
            default -> throw new IOException("Unexpected GOCA field");
        }
    }

    private void window(byte[] b) throws IOException {
        if (b.length==29 && Arrays.equals(Arrays.copyOf(b,9),new byte[]{(byte)0xf7,7,(byte)0xb0,0,0,2,0,1,0}))
            b=Arrays.copyOfRange(b,9,b.length);
        require(b.length==20 && u16(b,0)==0xf612 && (compact ? b[2]==0 : b[2]==0x40 || b[2]==0x50)
                && b[3]==0 && b[4]==0 && b[5]==0 && u16(b,6)>0 && u16(b,6)==u16(b,8));
        scale=720.0/u16(b,6);
        var box=area.resolve(origin);
        require(Math.abs((signed(b,14)-signed(b,12))*scale-box.width())<1e-6
                && Math.abs((signed(b,18)-signed(b,16))*scale-box.height())<1e-6);
        left=box.x()-scale*signed(b,12);
        top=box.y()+scale*signed(b,18);
        double x=box.x(), y=box.y(), r=x+box.width(), bottom=y+box.height();
        state=GraphicsState.INITIAL.clip(List.of(new Move(x,y),new To(r,y),new To(r,bottom),
                new To(x,bottom),new Close()));
    }

    void finish(List<Mark> marks) throws IOException {
        byte[] b=data.toByteArray();
        require(state!=null && b.length>0);
        for (int i=0; i<b.length;) {
            require(b.length-i>=14 && u16(b,i)==0x700c && u16(b,i+6)==0);
            int end=i+14+u16(b,i+8);
            require(end<=b.length);
            new Drawing(marks).orders(b,i+14,end);
            i=end;
        }
    }

    private final class Drawing {
        private final List<Mark> output;
        private final List<Segment> path=new ArrayList<>();
        private double x=left,y=top, width=scale;
        private int color=0xff000000;
        private boolean filling, boundary, alternate;
        private int p=1,q=1,r,s;

        Drawing(List<Mark> output) { this.output=output; }
        double x(byte[] b,int i) { return left+scale*signed(b,i); }
        double y(byte[] b,int i) { return top-scale*signed(b,i); }

        void emit() throws IOException {
            require(path.size()>=2);
            budget.reserveOutlineSegments(path.size()+5);
            var shape=new Path(path,filling?color:null,(!filling || boundary)?color:null,width,filling && alternate);
            output.add(new Positioned(shape,state));
            path.clear();
        }

        void orders(byte[] b,int i,int end) throws IOException {
            while (i<end) {
                require(end-i>=2);
                require(path.size() < 65536);
                int op=b[i++]&255, n=b[i++]&255;
                if (op==0x19) { require(!filling); width=Math.max(1,n)*scale; continue; }
                if (op==0x68) {
                    require(!filling && (n==0x80 || n==0xc0 || n==0xa0 || n==0xe0 || (compact && n==0x40)));
                    filling=true;
                    boundary=(n&0x40)!=0;
                    alternate=(n&0x20)==0;
                    continue;
                }
                require(i+n<=end);
                int next=i+n;
                switch (op) {
                    case 0x01 -> { } // comment
                    case 0x60 -> {
                        require(filling && n==0 && !path.isEmpty());
                        if (!(path.getLast() instanceof Close)) path.add(new Close());
                        emit();
                        filling=false;
                    }
                    case 0x11 -> {
                        require(!filling && n==2);
                        width=scale*(u16(b,i)==0 ? 1 : u16(b,i)/256.0);
                    }
                    case 0x80,0xc0 -> {
                        require(path.isEmpty() && n==(op==0x80 ? 6 : 10) && u16(b,i)==0x2000);
                        if (op==0xc0) { x=x(b,i+2); y=y(b,i+4); }
                        double right=x(b,next-4), bottom=y(b,next-2);
                        path.add(new Move(x,y));
                        path.add(new To(right,y));
                        path.add(new To(right,bottom));
                        path.add(new To(x,bottom));
                        path.add(new Close());
                        if (!filling) emit();
                    }
                    case 0xb2 -> {
                        if (!filling && n==14 && u16(b,i)==4 && u16(b,i+2)==0 && u16(b,i+4)==0
                                && u16(b,i+6)==0x0808 && u16(b,i+8)==0x0808 && u24(b,i+10)==0) {
                            color=0xff000000 | (255-(b[i+13]&255))*0x010101;
                            break;
                        }
                        require(!filling && (n==13 || (compact && n==9)) && u16(b,i)==1);
                        if (n==13) require(u16(b,i+2)==0 && u16(b,i+4)==0);
                        require(u16(b,next-7)==0x0808 && u16(b,next-5)==0x0800);
                        color=0xff000000 | u24(b,next-3);
                    }
                    case 0x21 -> {
                        require(n==4 && path.isEmpty());
                        x=x(b,i); y=y(b,i+2);
                    }
                    case 0x22 -> {
                        require(n==8);
                        p=signed(b,i); q=signed(b,i+2); r=signed(b,i+4); s=signed(b,i+6);
                    }
                    case 0x81,0xc1,0xa5,0xe5 -> {
                        if ((op&0x40)!=0) {
                            require(n>=4 && path.isEmpty());
                            x=x(b,i); y=y(b,i+2); i+=4;
                        }
                        boolean curve=(op&0x20)!=0;
                        int step=curve?12:4;
                        require(next>i && (next-i)%step==0);
                        if (path.isEmpty()) path.add(new Move(x,y));
                        for (;i<next;i+=step) {
                            x=x(b,i+step-4); y=y(b,i+step-2);
                            path.add(curve ? new Cubic(x(b,i),y(b,i+2),x(b,i+4),y(b,i+6),x,y) : new To(x,y));
                        }
                        if (!filling) emit();
                    }
                    case 0x87,0xc7,0xa3,0xe3 -> arc(op,b,i,n);
                    default -> throw new IOException("Unsupported GOCA order "+Integer.toHexString(op));
                }
                i=next;
            }
            require(!filling);
        }

        private double angle(byte[] b,int i) throws IOException {
            require(b[i]>=0);
            return Math.toRadians((u16(b,i)+u16(b,i+2)/65536.0)%360);
        }

        // Transform circular cubic segments of at most 45 degrees by GSAP's matrix.
        private void arc(int op,byte[] b,int i,int n) throws IOException {
            boolean given=(op&0x40)!=0, partial=(op&0x20)!=0;
            require(n==(partial?14:2)+(given?4:0) && path.isEmpty());
            if (given) { x=x(b,i); y=y(b,i+2); i+=4; }
            double cx=x,cy=y;
            if (partial) { cx=x(b,i); cy=y(b,i+2); i+=4; }
            double k=scale*u16(b,i)/256.0;
            double start=partial?angle(b,i+2):0;
            double sweep=partial?angle(b,i+6):2*Math.PI;
            require(k>0 && sweep>0);
            var matrix=new Transform(k*p,-k*s,k*r,-k*q,cx,cy);
            var first=matrix.apply(Math.cos(start),Math.sin(start));
            if (partial) {
                path.add(new Move(x,y));
                path.add(new To(first.x(),first.y()));
            } else path.add(new Move(first.x(),first.y()));
            int count=(int)Math.ceil(sweep/(Math.PI/4));
            double step=sweep/count, h=4.0/3*Math.tan(step/4);
            for (int j=0;j<count;j++) {
                double a=start+j*step, z=a+step;
                var c1=matrix.apply(Math.cos(a)-h*Math.sin(a),Math.sin(a)+h*Math.cos(a));
                var c2=matrix.apply(Math.cos(z)+h*Math.sin(z),Math.sin(z)-h*Math.cos(z));
                var end=matrix.apply(Math.cos(z),Math.sin(z));
                path.add(new Cubic(c1.x(),c1.y(),c2.x(),c2.y(),end.x(),end.y()));
                if (partial) { x=end.x(); y=end.y(); }
            }
            if (!partial) path.add(new Close());
            if (!filling) emit();
        }
    }
}
