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
