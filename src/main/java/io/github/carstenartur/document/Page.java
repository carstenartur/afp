package io.github.carstenartur.document;

import java.io.IOException;
import java.util.List;

/** Synchronous display list in points, top-left origin. Resources are borrowed during replay. */
public interface Page {
    double width();

    double height();

    void replay(Canvas canvas) throws IOException;

    @FunctionalInterface
    interface Sink {
        void accept(Page page) throws IOException;
    }

    @FunctionalInterface
    interface Shape {
        void trace(Pen pen);
    }

    interface Pen {
        void move(double x, double y);

        void line(double x, double y);

        void curve(double a, double b, double c, double d, double x, double y);

        void close();
    }

    /** PDF/PostScript cap and join codes. Width and dash lengths are in local coordinates. */
    record Stroke(double width, int cap, int join, double miter, List<Double> dash, double phase) {
        public Stroke {
            dash = List.copyOf(dash);
        }
    }

    /** Colors are packed sRGB ARGB. A null paint omits that operation. */
    interface Canvas {
        void save();

        void restore();

        void transform(double a, double b, double c, double d, double e, double f);

        void clip(Shape shape, boolean evenOdd);

        void path(Shape shape, boolean evenOdd, Integer fill, Integer ink, Stroke stroke);

        /** Optional memoization of an immutable filled shape by identity. */
        default void symbol(Object key, int cost, Shape shape, boolean evenOdd, int fill)
                throws IOException {
            path(shape, evenOdd, fill, null, null);
        }

        /** Logical family, Unicode text and baseline origin. */
        void text(String family, String text, double size, double x, double y, int color)
                throws IOException;

        /** Intrinsic pixel-size rectangle at the origin. Keys must identify immutable resources. */
        void jpeg(Object key, int width, int height, java.util.function.Supplier<byte[]> encoded)
                throws IOException;

        /** Unit rectangle at the origin. Input is straight-alpha row-major ARGB, top row first. */
        void pixels(int width, int height, int[] argb) throws IOException;
    }
}
