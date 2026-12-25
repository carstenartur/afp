package io.github.carstenartur.afp.model;

import java.nio.charset.Charset;
import java.util.Map;
import java.util.Objects;

/** Explicit font mapping with optional Unicode advance widths in points. */
public record FontResource(String family, Charset charset, double size, Map<Integer,Double> advances) {
    public FontResource {
        Objects.requireNonNull(family);
        Objects.requireNonNull(charset);
        if (family.isBlank() || !Double.isFinite(size) || size <= 0) {
            throw new IllegalArgumentException("Invalid font");
        }
        advances = Map.copyOf(advances);
        for (var entry : advances.entrySet()) {
            if (!Character.isValidCodePoint(entry.getKey()) || !Double.isFinite(entry.getValue())
                    || entry.getValue() < 0) throw new IllegalArgumentException("Invalid glyph advance");
        }
    }
    /** Returns empty when any required advance is unknown. */
    public java.util.OptionalDouble advance(String text) {
        double sum = 0;
        if (!text.isEmpty() && advances.isEmpty()) return java.util.OptionalDouble.empty();
        for (int offset = 0; offset < text.length();) {
            int cp = text.codePointAt(offset);
            offset += Character.charCount(cp);
            Double width = advances.get(cp);
            if (width == null) return java.util.OptionalDouble.empty();
            sum += width;
        }
        return Double.isFinite(sum) ? java.util.OptionalDouble.of(sum) : java.util.OptionalDouble.empty();
    }
}
