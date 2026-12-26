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

    private final PhotoCache photos;

    /** Bounded decoded JPEG cache. Share across a single document's sequential pages. */
    public static final class PhotoCache {
        private final java.util.IdentityHashMap<PageModel.Jpeg,java.awt.image.BufferedImage> decoded=
                new java.util.IdentityHashMap<>();
        private int pixels;

        private java.awt.image.BufferedImage get(PageModel.Jpeg jpeg) throws java.io.IOException {
            var image=decoded.get(jpeg);
            if (image!=null) return image;
            int size=jpeg.width()*jpeg.height();
            if (pixels+size>16_000_000 || decoded.size()>=256) {
                decoded.clear();
                pixels=0;
            }
            image=new io.github.carstenartur.afp.model.JpegRasterCodec().decodeImage(
                    jpeg.bytes(),jpeg.width(),jpeg.height(),16_000_000);
            decoded.put(jpeg,image);
            pixels+=size;
            return image;
        }
    }

    public Java2DRenderer(Graphics2D target) { this(target,new PhotoCache()); }

    public Java2DRenderer(Graphics2D target,PhotoCache photos) {
        this.target = Objects.requireNonNull(target);
        this.photos = Objects.requireNonNull(photos);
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
                            switch (path.fillStyle()) {
                                case null -> graphics.setColor(new Color(path.fillArgb(), true));
                                case PageModel.Gradient g -> graphics.setPaint(gradient(g));
                                case PageModel.Image tile -> graphics.setPaint(new java.awt.TexturePaint(
                                        RasterImages.toBufferedImage(tile),new java.awt.geom.Rectangle2D.Double(
                                                tile.x(),tile.y(),tile.width(),tile.height())));
                            }
                            graphics.fill(shape);
                        }
                        if (path.strokeArgb() != null) {
                            graphics.setColor(new Color(path.strokeArgb(), true));
                            var style = path.stroke();
                            int cap = switch (style.cap()) {
                                case BUTT -> BasicStroke.CAP_BUTT;
                                case ROUND -> BasicStroke.CAP_ROUND;
                                case SQUARE -> BasicStroke.CAP_SQUARE;
                            };
                            int join = switch (style.join()) {
                                case MITER -> BasicStroke.JOIN_MITER;
                                case ROUND -> BasicStroke.JOIN_ROUND;
                                case BEVEL -> BasicStroke.JOIN_BEVEL;
                            };
                            float[] dash = style.dash().isEmpty() ? null : new float[style.dash().size()];
                            if (dash != null)
                                for (int i=0;i<dash.length;i++) dash[i]=style.dash().get(i).floatValue();
                            graphics.setStroke(new BasicStroke((float)path.strokeWidth(),cap,join,4,dash,0));
                            graphics.draw(shape);
                        }
                    }
                    case PageModel.Jpeg jpeg -> {
                        try {
                            if (graphics.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION)==null)
                                graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            graphics.drawImage(photos.get(jpeg),0,0,null);
                        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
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
                            new Java2DRenderer(local,photos).render(new PageModel(page.width(), page.height(), java.util.List.of(positioned.mark())));
                        } finally { local.dispose(); }
                    }
                    case PageModel.Line line -> {
                        graphics.setColor(new Color(line.argb(), true));
                        graphics.setStroke(new BasicStroke((float) line.width(),BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
                        graphics.draw(new Line2D.Double(line.x1(), line.y1(), line.x2(), line.y2()));
                    }
                }
            }
        } finally {
            graphics.dispose();
        }
    }
    private static java.awt.Paint gradient(PageModel.Gradient g) {
        float[] offsets=new float[g.stops().size()];
        Color[] colors=new Color[offsets.length];
        for (int i=0;i<offsets.length;i++) {
            offsets[i]=(float)g.stops().get(i).offset();
            colors[i]=new Color(g.stops().get(i).argb(),true);
        }
        var cycle=switch (g.spread()) {
            case PAD -> java.awt.MultipleGradientPaint.CycleMethod.NO_CYCLE;
            case REPEAT -> java.awt.MultipleGradientPaint.CycleMethod.REPEAT;
            case REFLECT -> java.awt.MultipleGradientPaint.CycleMethod.REFLECT;
        };
        var space=java.awt.MultipleGradientPaint.ColorSpaceType.SRGB;
        var origin=new java.awt.geom.Point2D.Double();
        var tx=affine(g.transform());
        return g.radial() ? new java.awt.RadialGradientPaint(origin,1,origin,offsets,colors,cycle,space,tx)
                : new java.awt.LinearGradientPaint(origin,new java.awt.geom.Point2D.Double(1,0),
                        offsets,colors,cycle,space,tx);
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
