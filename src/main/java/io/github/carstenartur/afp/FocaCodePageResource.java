package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Parsed single-byte resource; usage flags and default glyph are retained, not applied. */
public record FocaCodePageResource(FocaCodePageControl control,
                                   Map<Integer, FocaCodePageIndex.Entry> entries) {
    public FocaCodePageResource {
        Objects.requireNonNull(control);
        entries = Map.copyOf(entries);
    }

    public Optional<FocaCodePageIndex.Entry> lookup(int code) {
        if (code < 0 || code > 255) throw new IllegalArgumentException("Invalid code");
        return Optional.ofNullable(entries.get(code));
    }

    public static final class Builder {
        private FocaCodePageControl control;
        private final FocaCodePageIndex.Builder index = new FocaCodePageIndex.Builder();

        public void control(byte[] body) throws IOException {
            if (control != null) throw new IOException("Duplicate CPC");
            control = FocaCodePageControl.parse(body);
        }

        public void index(byte[] body) throws IOException {
            if (control == null) throw new IOException("CPI before CPC");
            index.add(body, control.groupLength());
        }

        public FocaCodePageResource finish() throws IOException {
            if (control == null || index.snapshot().isEmpty())
                throw new IOException("Incomplete code page resource");
            return new FocaCodePageResource(control, index.snapshot());
        }
    }
}
