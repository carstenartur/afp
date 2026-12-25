package io.github.carstenartur.afp;

import java.awt.geom.PathIterator;
import java.io.IOException;
import java.util.ArrayList;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;

/** Shared path conversion and complexity accounting for outline fonts. */
final class GlyphOutline {
    private GlyphOutline() {}

    static PageModel.Path path(PathIterator it,DocumentBudget budget) throws IOException {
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
}
