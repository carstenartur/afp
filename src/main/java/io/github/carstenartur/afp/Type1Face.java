package io.github.carstenartur.afp;

import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.fontbox.type1.Type1Font;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;

/** AFPC-0007-06, single Type 1 PFB object, relative metrics and ASCII FNN names. */
final class Type1Face implements FocaFace {
    private final FocaCodePageResource page;
    private final Map<String,Glyph> glyphs=new HashMap<>();
    private final double space;

    private Type1Face(FocaCodePageResource page,double space) {
        this.page=page;
        this.space=space;
    }

    static Type1Face read(InputStream input,FocaCodePageResource page,DocumentBudget budget) throws IOException {
        var names=new ByteArrayOutputStream();
        var patterns=new ByteArrayOutputStream();
        Map<Integer,byte[]> fields=new HashMap<>();
        StructuredField f;
        while ((f=StructuredField.read(input))!=null) {
            byte[] b=f.body();
            switch (f.identifier()) {
                case 0xd3ab89 -> names.writeBytes(b);
                case 0xd3ee89 -> patterns.writeBytes(b);
                default -> {
                    if (fields.put(f.identifier(),b)!=null) throw new IOException("Multiple outline rotations");
                }
            }
        }
        byte[] ctrl=fields.get(0xd3a789), desc=fields.get(0xd3a689), orient=fields.get(0xd3ae89);
        if (ctrl.length!=42 || ctrl[0]!=1 || ctrl[2]!=0 || ctrl[3]!=0 || ctrl[4]!=2 || ctrl[5]!=2 || u16(ctrl,6)!=1000 || u16(ctrl,8)!=1000
                || ctrl[14]!=26 || ctrl[20]!=22 || ctrl[21]!=0 || ctrl[35]!=12
                || desc.length!=80 || orient.length!=26 || u16(orient,2)!=0 || orient[12]!=0
                || fields.get(0xd3ac89).length!=22 || fields.containsKey(0xd3a289))
            throw new IOException("Unsupported outline font control or orientation");
        double points=u16(desc,36)/10.0;
        if (points<=0 || points>3276.7) throw new IOException("Invalid outline point size");
        double scale=points/1000;
        var face=new Type1Face(page,scale*u16(orient,8));
        int stride=ctrl[15];
        byte[] index=fields.get(0xd38c89);
        if ((stride!=10 && stride!=28) || index.length%stride!=0) throw new IOException("Invalid outline FNI");
        Map<String,Integer> widths=new HashMap<>();
        for (int i=0;i<index.length;i+=stride)
            if (widths.put(FocaRasterFont.name(index,i),u16(index,i+8))!=null)
                throw new IOException("Duplicate outline index");
        byte[] fnn=names.toByteArray(), data=patterns.toByteArray();
        int count=u16(ctrl,40), first=2+12*count;
        if (i32(ctrl,36)!=fnn.length || first>fnn.length || fnn[0]!=2 || fnn[1]!=3
                || i32(ctrl,28)!=data.length || data.length<10 || i32(data,0)!=data.length)
            throw new IOException("Invalid FNN or FNG size or format");
        int start=8+u16(data,8);
        if (start<10 || start>=data.length) throw new IOException("Invalid PFB identifier");
        byte[] sum=new byte[4];
        for (int i=start;i<data.length;i++) sum[(i-start)%4]+=data[i];
        if (!Arrays.equals(sum,0,4,data,4,8)) throw new IOException("PFB checksum mismatch");
        Map<Integer,String> labels=new HashMap<>();
        for (int i=first;i<fnn.length;) {
            int n=Byte.toUnsignedInt(fnn[i]);
            if (n<2 || n>128 || n>fnn.length-i) throw new IOException("Invalid outline label");
            for (int j=i+1;j<i+n;j++) if (fnn[j]<33 || fnn[j]>126) throw new IOException("Invalid ASCII glyph name");
            labels.put(i,new String(fnn,i+1,n-1,StandardCharsets.US_ASCII));
            i+=n;
        }

        try {
            var font=Type1Font.createWithPFB(Arrays.copyOfRange(data,start,data.length));
            if (font.getPaintType()!=0) throw new IOException("Unsupported stroked font");
            var m=font.getFontMatrix();
            var transform=new AffineTransform(points*m.get(0).doubleValue(),-points*m.get(1).doubleValue(),
                    points*m.get(2).doubleValue(),-points*m.get(3).doubleValue(),
                    points*m.get(4).doubleValue(),-points*m.get(5).doubleValue());
            for (int i=2;i<first;i+=12) {
                String id=FocaRasterFont.name(fnn,i), label=labels.get(i32(fnn,i+8));
                if (label==null || !font.hasGlyph(label)) throw new IOException("Unresolved Type 1 name for "+id);
                var path=path(font.getPath(label).getPathIterator(transform),budget);
                double advance=scale*widths.getOrDefault(id,u16(orient,20));
                if (face.glyphs.put(id,new Glyph(path,advance))!=null) throw new IOException("Duplicate FNN name");
            }
        } catch (RuntimeException e) { throw new IOException("Invalid Type 1 font",e); }
        return face;
    }

    private static PageModel.Path path(PathIterator it,DocumentBudget budget) throws IOException {
        var segments=new ArrayList<PageModel.Segment>();
        double[] c=new double[6];
        for (;!it.isDone();it.next()) {
            budget.reserveOutlineSegments(1);
            segments.add(switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> new PageModel.Move(c[0],c[1]);
                case PathIterator.SEG_LINETO -> new PageModel.To(c[0],c[1]);
                case PathIterator.SEG_QUADTO -> new PageModel.Quad(c[0],c[1],c[2],c[3]);
                case PathIterator.SEG_CUBICTO -> new PageModel.Cubic(c[0],c[1],c[2],c[3],c[4],c[5]);
                case PathIterator.SEG_CLOSE -> new PageModel.Close();
                default -> throw new IOException("Unknown outline segment");
            });
        }
        return segments.isEmpty()?null:new PageModel.Path(segments,0xff000000,null,1);
    }

    private static int i32(byte[] b,int i) { return ByteBuffer.wrap(b).getInt(i); }
    private static int u16(byte[] b,int i) { return Short.toUnsignedInt(ByteBuffer.wrap(b).getShort(i)); }

    @Override public Glyph resolve(int code,Double variableSpace) throws IOException {
        return FocaFace.lookup(page,glyphs,space,code,variableSpace);
    }
}
