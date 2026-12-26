package io.github.carstenartur.afp.render;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;
import java.util.Objects;

/** Draws in point coordinates using the caller's existing device transform. */
public final class Java2DRenderer implements PageRenderer {
    private final Graphics2D target;

    public Java2DRenderer(Graphics2D target) {
        this.target = Objects.requireNonNull(target);
    }

    @Override public void render(PageModel page) {
        Graphics2D graphics = (Graphics2D) target.create();
        try {
            for (var mark : page.marks()) {
                switch (mark) {
                    case PageModel.Text text -> {
                        graphics.setColor(new Color(text.argb(), true));
                        graphics.setFont(new Font(text.fontFamily(), Font.PLAIN, 1)
                                .deriveFont((float) text.size()));
                        graphics.drawString(text.value(), (float) text.x(), (float) text.y());
                    }
                    case PageModel.Path path -> {
                        var shape = shape(path.segments());
                        if (path.evenOdd()) shape.setWindingRule(java.awt.geom.Path2D.WIND_EVEN_ODD);
                        if (path.fillArgb() != null) {
                            graphics.setColor(new Color(path.fillArgb(), true));
                            graphics.fill(shape);
                        }
                        if (path.strokeArgb() != null) {
                            graphics.setColor(new Color(path.strokeArgb(), true));
                            graphics.setStroke(new BasicStroke((float) path.strokeWidth(), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4));
                            graphics.draw(shape);
                        }
                    }
                    case PageModel.Image image -> {
                        var placement = new java.awt.geom.AffineTransform();
                        placement.translate(image.x(), image.y());
                        placement.scale(image.width()/image.pixelWidth(), image.height()/image.pixelHeight());
                        graphics.drawImage(RasterImages.toBufferedImage(image), placement, null);
                    }
                    case PageModel.Positioned positioned -> {
                        var local = (Graphics2D) graphics.create();
                        try {
                            for (var clip : positioned.state().clips()) {
                                local.clip(affine(clip.transform()).createTransformedShape(shape(clip.segments())));
                            }
                            local.transform(affine(positioned.state().transform()));
                            new Java2DRenderer(local).render(new PageModel(page.width(), page.height(), java.util.List.of(positioned.mark())));
                        } finally { local.dispose(); }
                    }
                    case PageModel.Line line -> {
                        graphics.setColor(new Color(line.argb(), true));
                        graphics.setStroke(new BasicStroke((float) line.width()));
                        graphics.draw(new Line2D.Double(line.x1(), line.y1(), line.x2(), line.y2()));
                    }
                }
            }
        } finally {
            graphics.dispose();
        }
    }
    private static java.awt.geom.AffineTransform affine(io.github.carstenartur.afp.model.Transform t) {
        return new java.awt.geom.AffineTransform(t.a(), t.b(), t.c(), t.d(), t.e(), t.f());
    }
    private static java.awt.geom.Path2D.Double shape(java.util.List<PageModel.Segment> segments) {
                        var shape = new java.awt.geom.Path2D.Double();
                        for (var segment : segments) {
                            switch (segment) {
                                case PageModel.Move m -> shape.moveTo(m.x(), m.y());
                                case PageModel.To t -> shape.lineTo(t.x(), t.y());
                                case PageModel.Quad q -> shape.quadTo(q.cx(), q.cy(), q.x(), q.y());
                                case PageModel.Cubic c -> shape.curveTo(c.cx1(), c.cy1(), c.cx2(), c.cy2(), c.x(), c.y());
                                case PageModel.Close ignored -> shape.closePath();
                            }
                        }

        return shape;
    }
}
