package io.github.carstenartur.afp.render;

import java.util.List;
import java.util.Objects;

/** Resolved page geometry in points (1/72 inch), origin at top left. */
public record PageModel(double width, double height, List<Mark> marks) {
    public PageModel {
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid page dimensions");
        }
        marks = List.copyOf(marks);
    }

    /** Initial display-list subset. More mark types require explicit backend support. */
    public sealed interface Mark permits Text, Line, Path, Positioned, Image {}

    /** Baseline position; font family is a resolved logical name, not an AFP identifier. */
    public record Text(double x, double y, String value, String fontFamily, double size, int argb)
            implements Mark {
        public Text {
            Objects.requireNonNull(value);
            Objects.requireNonNull(fontFamily);
            finite(x, y, size);
            if (size <= 0) throw new IllegalArgumentException("Invalid font size");
        }
    }

    public record Line(double x1, double y1, double x2, double y2, double width, int argb)
            implements Mark {
        public Line {
            finite(x1, y1, x2, y2, width);
            if (width <= 0) throw new IllegalArgumentException("Invalid stroke width");
        }
    }

    public sealed interface Segment permits Move, To, Quad, Cubic, Close {}
    public record Move(double x, double y) implements Segment { public Move { finite(x,y); } }
    public record To(double x, double y) implements Segment { public To { finite(x,y); } }
    public record Quad(double cx, double cy, double x, double y) implements Segment {
        public Quad { finite(cx,cy,x,y); }
    }
    public record Cubic(double cx1, double cy1, double cx2, double cy2, double x, double y) implements Segment {
        public Cubic { finite(cx1,cy1,cx2,cy2,x,y); }
    }
    public record Close() implements Segment {}
    /** Nonzero winding; null paint means no fill or stroke. */
    public record Path(List<Segment> segments, Integer fillArgb, Integer strokeArgb, double strokeWidth) implements Mark {
        public Path {
            segments = List.copyOf(segments);
            if (segments.isEmpty() || !(segments.getFirst() instanceof Move)) {
                throw new IllegalArgumentException("Path must start with move");
            }
            finite(strokeWidth);
            if (strokeWidth <= 0 || fillArgb == null && strokeArgb == null) {
                throw new IllegalArgumentException("Invalid path paint");
            }
        }
    }

    /** Absolute page-space state; paint is carried by the enclosed mark. */
    public record Positioned(Mark mark, io.github.carstenartur.afp.model.GraphicsState state) implements Mark {
        public Positioned {
            Objects.requireNonNull(mark);
            Objects.requireNonNull(state);
            if (mark instanceof Positioned) throw new IllegalArgumentException("Nested positioned mark");
        }
    }

    /** Immutable straight-alpha sRGB pixels, row-major, with point-space placement. */
    public record Image(double x, double y, double width, double height, int pixelWidth,
                        int pixelHeight, int[] argb) implements Mark {
        public Image {
            finite(x,y,width,height);
            if (width <= 0 || height <= 0 || pixelWidth <= 0 || pixelHeight <= 0
                    || (long) pixelWidth * pixelHeight != argb.length) {
                throw new IllegalArgumentException("Invalid raster geometry");
            }
            argb = argb.clone();
        }
        @Override public int[] argb() { return argb.clone(); }
        public java.awt.image.BufferedImage toBufferedImage() {
            var image = new java.awt.image.BufferedImage(pixelWidth, pixelHeight,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0,0,pixelWidth,pixelHeight,argb,0,pixelWidth);
            return image;
        }
    }

    private static void finite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite geometry");
        }
    }
}
