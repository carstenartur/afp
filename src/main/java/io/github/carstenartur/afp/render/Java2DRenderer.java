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
                        var shape = new java.awt.geom.Path2D.Double();
                        for (var segment : path.segments()) {
                            switch (segment) {
                                case PageModel.Move m -> shape.moveTo(m.x(), m.y());
                                case PageModel.To t -> shape.lineTo(t.x(), t.y());
                                case PageModel.Quad q -> shape.quadTo(q.cx(), q.cy(), q.x(), q.y());
                                case PageModel.Cubic c -> shape.curveTo(c.cx1(), c.cy1(), c.cx2(), c.cy2(), c.x(), c.y());
                                case PageModel.Close ignored -> shape.closePath();
                            }
                        }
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
}
