package io.github.carstenartur.afp.render;

import io.github.carstenartur.document.desktop.PolygonRasterizer;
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

    private static java.awt.geom.Path2D.Double outline(PageModel.Path path) {
        var result=shape(path.segments());
        if (path.evenOdd()) result.setWindingRule(java.awt.geom.Path2D.WIND_EVEN_ODD);
        return result;
    }

    /** Bounded decoded JPEG cache. Share across a single document's sequential pages. */
    public static final class PhotoCache {
        private final java.util.IdentityHashMap<PageModel.Jpeg,java.awt.image.BufferedImage> decoded=
                new java.util.IdentityHashMap<>();
        private int pixels;

        private java.awt.image.BufferedImage get(PageModel.Jpeg jpeg,int level) throws java.io.IOException {
            var image=decoded.get(jpeg);
            int width=Math.max(1,jpeg.width()>>level),height=Math.max(1,jpeg.height()>>level);
            if (image!=null) {
                if (image.getWidth()==width && image.getHeight()==height) return image;
                pixels-=image.getWidth()*image.getHeight();
                decoded.remove(jpeg);
            }
            int size=width*height;
            if (pixels+size>16_000_000 || decoded.size()>=256) {
                decoded.clear();
                pixels=0;
            }
            image=new io.github.carstenartur.afp.model.JpegRasterCodec().decodeImage(
                    jpeg.bytes(),jpeg.width(),jpeg.height(),16_000_000);
            // Low-pass before minification. Keep one resolution per source so
            // changing zoom cannot accumulate an unbounded pyramid.
            for (int i=1;i<=level;i++) {
                int w=Math.max(1,jpeg.width()>>i),h=Math.max(1,jpeg.height()>>i);
                var next=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g=next.createGraphics();
                try {
                    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(image,0,0,w,h,null);
                } finally { g.dispose(); }
                image=next;
            }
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

    /** Match the SVG default xMidYMid meet in the requested viewport, in caller units. */
    public void renderFitted(PageModel page,int width,int height) {
        if (width<=0 || height<=0) throw new IllegalArgumentException("Invalid viewport");
        double fit=Math.min(width/page.width(),height/page.height());
        var g=(Graphics2D)target.create();
        try {
            g.clipRect(0,0,width,height);
            g.translate((width-fit*page.width())/2,(height-fit*page.height())/2);
            g.scale(fit,fit);
            new Java2DRenderer(g,photos).render(page);
        } finally { g.dispose(); }
    }

    /** Optional shared scan converter for opaque paths on an RGB page. Other marks use Java2D. */
    public static void renderRgb(PageModel page, java.awt.image.BufferedImage image, double scale) {
        if (image.getType()!=java.awt.image.BufferedImage.TYPE_INT_RGB || !Double.isFinite(scale) || scale<=0)
            throw new IllegalArgumentException("Expected RGB target and positive scale");
        var graphics=image.createGraphics();
        try {
            graphics.scale(scale,scale);
            new Java2DRenderer(graphics).render(page,PolygonRasterizer.forImage(image,scale,0,0));
        } finally { graphics.dispose(); }
    }

    @Override public void render(PageModel page) { render(page,null); }

    private void render(PageModel page, PolygonRasterizer polygons) {
        Graphics2D graphics = (Graphics2D) target.create();
        try {
            var outlines=new java.util.IdentityHashMap<PageModel.Path,java.awt.geom.Path2D.Double>();
            var base=graphics.getTransform();
            for (var mark : page.marks()) {
                switch (mark) {
                    case PageModel.Text text -> {
                        graphics.setColor(new Color(text.argb(), true));
                        graphics.setFont(new Font(text.fontFamily(), Font.PLAIN, 1)
                                .deriveFont((float) text.size()));
                        graphics.drawString(text.value(), (float) text.x(), (float) text.y());
                    }
                    case PageModel.Path path -> {
                        var shape = outline(path);
                        if (path.fillArgb() != null) {
                            switch (path.fillStyle()) {
                                case null -> graphics.setColor(new Color(path.fillArgb(), true));
                                case PageModel.Gradient g -> graphics.setPaint(gradient(g));
                                case PageModel.Image tile -> graphics.setPaint(new java.awt.TexturePaint(
                                        RasterImages.toBufferedImage(tile),new java.awt.geom.Rectangle2D.Double(
                                                tile.x(),tile.y(),tile.width(),tile.height())));
                            }
                            boolean painted=false;
                            if (polygons!=null && path.fillStyle()==null && path.fillArgb()>>>24==255) {
                                var flipped=(java.awt.geom.Path2D.Double)shape.clone();
                                flipped.transform(java.awt.geom.AffineTransform.getScaleInstance(1,-1));
                                painted=polygons.fill(flipped,path.fillArgb());
                            }
                            if (!painted) graphics.fill(shape);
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
                            int level=0;
                            if (graphics.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION)==null) {
                                var tx=graphics.getTransform();
                                double scale=Math.max(Math.hypot(tx.getScaleX(),tx.getShearY()),
                                        Math.hypot(tx.getScaleY(),tx.getShearX()));
                                while (scale<=0.5 && level<15) { level++; scale*=2; }
                                graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            }
                            graphics.drawImage(photos.get(jpeg,level),0,0,jpeg.width(),jpeg.height(),null);
                        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                    }
                    case PageModel.Image image -> {
                        var placement = new java.awt.geom.AffineTransform();
                        placement.translate(image.x(), image.y());
                        placement.scale(image.width()/image.pixelWidth(), image.height()/image.pixelHeight());
                        graphics.drawImage(RasterImages.toBufferedImage(image), placement, null);
                    }
                    case PageModel.Positioned positioned -> {
                        // Glyph fills have no local clip or stroke to isolate. Reuse the
                        // page transform and build each shared outline once per page.
                        if (positioned.mark() instanceof PageModel.Path path && path.fillStyle()==null
                                && path.fillArgb()!=null && path.strokeArgb()==null && positioned.state().clips().isEmpty()) {
                            var tx=positioned.state().transform();
                            if (tx.a()==1 && tx.b()==0 && tx.c()==0 && tx.d()==1) graphics.translate(tx.e(),tx.f());
                            else graphics.transform(affine(tx));
                            if (graphics.getColor().getRGB()!=path.fillArgb() || !(graphics.getPaint() instanceof Color))
                                graphics.setColor(new Color(path.fillArgb(),true));
                            graphics.fill(outlines.computeIfAbsent(path,Java2DRenderer::outline));
                            graphics.setTransform(base);
                            break;
                        }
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
