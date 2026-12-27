package io.github.carstenartur.afp;

import com.google.zxing.datamatrix.encoder.*;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.util.*;

/** BCOCA ECC 200, numeric data, explicit square size and unrotated page placement. */
final class MatrixBarcode {
    private String name;
    private ObjectAreaDescriptor area;
    private ObjectAreaPosition origin;
    private int units;
    private double module;

    boolean accept(StructuredField field,List<PageModel.Mark> marks,DocumentBudget budget) throws IOException {
        int id=field.identifier();
        if (id!=0xd3a8eb && name==null) return false;
        byte[] b=field.body();
        switch (id) {
            case 0xd3a8eb -> name=FormResources.key(b,0);
            case 0xd3a8c7,0xd3a9c7 -> { }
            case 0xd3a66b -> area=ObjectAreaDescriptor.read(b);
            case 0xd3ac6b -> {
                if (b.length!=24 || b[23]!=1) throw new IOException("Expected page-relative barcode");
                b[23]=0;
                origin=ObjectAreaPosition.read(b);
            }
            case 0xd3abeb -> {
                if (!Arrays.equals(b,new byte[]{0,5,3,4,0})) throw new IOException("Unsupported barcode mapping");
            }
            case 0xd3a6eb -> {
                if (b.length!=23 || FontTriplets.u16(b,0)!=0 || (units=FontTriplets.u16(b,2))==0
                        || units!=FontTriplets.u16(b,4) || FontTriplets.u16(b,6)!=65535 || FontTriplets.u16(b,8)!=65535
                        || FontTriplets.u16(b,10)!=0 || b[12]!=28 || b[13]!=0 || FontTriplets.u16(b,15)!=0
                        || b[17]==0 || b[17]==-1) throw new IOException("Unsupported BCOCA descriptor");
                module=(b[17]&255)*0.072;
            }
            case 0xd3eeeb -> marks.add(symbol(b,budget));
            case 0xd3a9eb -> {
                if (!FormResources.key(b,0).equals(name)) throw new IOException("Barcode name mismatch");
                name=null;
            }
            default -> throw new IOException("Invalid barcode field");
        }
        return true;
    }

    private PageModel.Path symbol(byte[] b,DocumentBudget budget) throws IOException {
        if (b.length<=15 || b.length>271 || b[0]!=(byte)0x80 || b[5]!=0 || area==null || origin==null)
            throw new IOException("Unsupported barcode data");
        for (int i=10;i<15;i++) if (b[i]!=0) throw new IOException("Unsupported barcode options");
        var digits=new StringBuilder();
        for (int i=15;i<b.length;i++) {
            if (b[i]<'0' || b[i]>'9') throw new IOException("Expected ASCII digits");
            digits.append((char)b[i]);
        }
        int n=FontTriplets.u16(b,6);
        if (n<10 || n>26 || n!=FontTriplets.u16(b,8)) throw new IOException("Unsupported Data Matrix dimensions");
        var size=new com.google.zxing.Dimension(n,n);
        var info=SymbolInfo.lookup((digits.length()+1)/2,SymbolShapeHint.FORCE_SQUARE,size,size,false);
        if (info==null) throw new IOException("Invalid Data Matrix size or capacity");
        var encoded=HighLevelEncoder.encodeHighLevel(digits.toString(),SymbolShapeHint.FORCE_SQUARE,size,size);
        var matrix=new DefaultPlacement(ErrorCorrection.encodeECC200(encoded,info),n-2,n-2);
        matrix.place();
        var box=area.resolve(origin);
        double x=FontTriplets.u16(b,1)*720.0/units, y=FontTriplets.u16(b,3)*720.0/units;
        if (x+n*module>box.width() || y+n*module>box.height()) throw new IOException("Barcode outside object area");
        budget.reserveOutlineSegments(5*n*n);
        var path=new ArrayList<PageModel.Segment>();
        for (int row=0;row<n;row++) for (int col=0;col<n;col++) {
            // The one-region finder has solid left/bottom and alternating top/right edges.
            boolean black=col==0 || row==n-1 || (row==0 ? col%2==0 :
                    col==n-1 ? row%2==1 : matrix.getBit(col-1,row-1));
            if (!black) continue;
            double left=box.x()+x+col*module, top=box.y()+y+row*module;
            path.add(new PageModel.Move(left,top));
            path.add(new PageModel.To(left+module,top));
            path.add(new PageModel.To(left+module,top+module));
            path.add(new PageModel.To(left,top+module));
            path.add(new PageModel.Close());
        }
        return new PageModel.Path(path,0xff000000,null,1);
    }
}
