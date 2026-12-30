package io.github.carstenartur.afp.render;

import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.document.Page;

import java.io.IOException;
import java.util.List;

/** Zero-copy view of the existing public display list for format-independent sinks. */
public record DocumentPage(PageModel model) implements Page {
    @Override public io.github.carstenartur.document.structure.Structure structure() {
        var runs=new java.util.ArrayList<String>();
        for(var mark:model.marks()) {
            while(mark instanceof PageModel.Positioned positioned)mark=positioned.mark();
            if(mark instanceof PageModel.Text text)runs.add(text.value());
        }
        return io.github.carstenartur.document.structure.Structure.mapped(runs);
    }

    @Override
    public double width() {
        return model.width();
    }

    @Override
    public double height() {
        return model.height();
    }

    @Override
    public void replay(Canvas canvas) throws IOException {
        for (var mark : model.marks()) draw(canvas, mark);
    }

    private static void transform(Canvas c, Transform t) {
        c.transform(t.a(), t.b(), t.c(), t.d(), t.e(), t.f());
    }

    private static void draw(Canvas c, PageModel.Mark mark) throws IOException {
        switch (mark) {
            case PageModel.Positioned p -> {
                c.save();
                for (var clip : p.state().clips())
                    c.clip(shape(clip.segments(), clip.transform()), false);
                transform(c, p.state().transform());
                if (p.mark() instanceof PageModel.Path path
                        && path.strokeArgb() == null
                        && path.fillStyle() == null)
                    c.symbol(
                            path,
                            path.segments().size(),
                            shape(path.segments(), Transform.IDENTITY),
                            path.evenOdd(),
                            path.fillArgb(),path.fillCmyk());
                else draw(c, p.mark());
                c.restore();
            }
            case PageModel.Path p -> {
                if (p.fillStyle() instanceof PageModel.Gradient g) {
                    if (g.spread()!=PageModel.Spread.PAD)
                        throw new IOException("Repeating gradient requires a pattern");
                    var stops=new java.util.ArrayList<Page.Stop>();
                    for(var stop:g.stops()){
                        int rgb=stop.argb();
                        if(rgb>>>24!=255)throw new IOException("Gradient alpha requires a soft mask");
                        stops.add(new Page.Stop(stop.offset(),(rgb>>16&255)/255.,(rgb>>8&255)/255.,(rgb&255)/255.,stop.cmyk()));
                    }
                    c.save();
                    c.clip(shape(p.segments(),Transform.IDENTITY),p.evenOdd());
                    transform(c,g.transform());
                    c.shade(new Page.Gradient(g.radial()?List.of(0.,0.,0.,0.,0.,1.):List.of(0.,0.,1.,0.),
                            stops,true,true));
                    c.restore();
                    if(p.strokeArgb()==null)return;
                } else if (p.fillStyle()!=null)throw new IOException("Pattern requires a paint adapter");
                var s = p.stroke();
                int cap =
                        switch (s.cap()) {
                            case BUTT -> 0;
                            case ROUND -> 1;
                            case SQUARE -> 2;
                        };
                int join =
                        switch (s.join()) {
                            case MITER -> 0;
                            case ROUND -> 1;
                            case BEVEL -> 2;
                        };
                c.path(
                        shape(p.segments(), Transform.IDENTITY),
                        p.evenOdd(),
                        p.fillStyle()==null?p.fillArgb():null,
                        p.strokeArgb(),
                        new Stroke(p.strokeWidth(), cap, join, 10, s.dash(), 0),
                        p.fillStyle()==null?p.fillCmyk():null,p.strokeCmyk());
            }
            case PageModel.Line l ->
                    c.path(
                            p -> {
                                p.move(l.x1(), l.y1());
                                p.line(l.x2(), l.y2());
                            },
                            false,
                            null,
                            l.argb(),
                            new Stroke(l.width(), 0, 0, 10, List.of(), 0),null,l.cmyk());
            case PageModel.Text t ->
                    c.text(t.fontFamily(), t.value(), t.size(), t.x(), t.y(), t.argb(),t.cmyk());
            case PageModel.Jpeg j -> c.jpeg(j, j.width(), j.height(), j::bytes);
            case PageModel.Image i -> {
                if (i.vector() != null) throw new IOException("Unresolved SVG image");
                c.save();
                c.transform(i.width(), 0, 0, i.height(), i.x(), i.y());
                if (i.hasCmyk()) c.processPixels(i);
                else c.pixels(i.pixelWidth(), i.pixelHeight(), i.argb());
                c.restore();
            }
        }
    }

    private static Shape shape(List<PageModel.Segment> segments, Transform t) {
        return p -> {
            double x = 0, y = 0, sx = 0, sy = 0;
            for (var seg : segments) {
                switch (seg) {
                    case PageModel.Move m -> {
                        var a = t.apply(m.x(), m.y());
                        p.move(x = sx = a.x(), y = sy = a.y());
                    }
                    case PageModel.To m -> {
                        var a = t.apply(m.x(), m.y());
                        p.line(x = a.x(), y = a.y());
                    }
                    case PageModel.Quad q -> {
                        var b = t.apply(q.cx(), q.cy());
                        var a = t.apply(q.x(), q.y());
                        p.curve(
                                (x + 2 * b.x()) / 3,
                                (y + 2 * b.y()) / 3,
                                (a.x() + 2 * b.x()) / 3,
                                (a.y() + 2 * b.y()) / 3,
                                a.x(),
                                a.y());
                        x = a.x();
                        y = a.y();
                    }
                    case PageModel.Cubic q -> {
                        var b = t.apply(q.cx1(), q.cy1());
                        var d = t.apply(q.cx2(), q.cy2());
                        var a = t.apply(q.x(), q.y());
                        p.curve(b.x(), b.y(), d.x(), d.y(), x = a.x(), y = a.y());
                    }
                    case PageModel.Close ignored -> {
                        p.close();
                        x = sx;
                        y = sy;
                    }
                }
            }
        };
    }
}
