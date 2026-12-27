package io.github.carstenartur.afp;

import java.awt.geom.AffineTransform;
import java.io.*;
import org.apache.fontbox.type1.Type1Font;
import io.github.carstenartur.afp.model.DocumentBudget;

final class Type1Face {
    private Type1Face() {}
    static FocaFace read(InputStream input,FocaCodePageResource page,DocumentBudget budget,int height) throws IOException {
        try {
            return FocaOutline.read(input,page,height,(pfb,points)->{
                var font=Type1Font.createWithPFB(pfb);
                if (font.getPaintType()!=0) throw new IOException("Unsupported stroked font");
                var m=font.getFontMatrix();
                var transform=new AffineTransform(points*m.get(0).doubleValue(),-points*m.get(1).doubleValue(),
                        points*m.get(2).doubleValue(),-points*m.get(3).doubleValue(),
                        points*m.get(4).doubleValue(),-points*m.get(5).doubleValue());
                return label->{
                    if (!font.hasGlyph(label)) throw new IOException("Unresolved Type 1 name for "+label);
                    return GlyphOutline.path(font.getPath(label).getPathIterator(transform),budget);
                };
            });
        } catch (RuntimeException e) { throw new IOException("Invalid Type 1 font",e); }
    }
}
