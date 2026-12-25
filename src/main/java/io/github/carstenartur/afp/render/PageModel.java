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
    public sealed interface Mark permits Text, Line {}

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

    private static void finite(double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite geometry");
        }
    }
}
