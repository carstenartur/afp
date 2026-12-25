package io.github.carstenartur.afp.render;

import java.util.Locale;
import java.util.Objects;
import java.util.ServiceLoader;

/** Explicit format selection avoids ambiguous or destructive stream probing. */
public final class DocumentReaders {
    private DocumentReaders() {}

    public static DocumentReader forFormat(String format) {
        return select(format, ServiceLoader.load(DocumentReaderProvider.class));
    }

    static DocumentReader select(String format, Iterable<DocumentReaderProvider> providers) {
        String key = Objects.requireNonNull(format).strip().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) throw new IllegalArgumentException("Empty format");
        DocumentReaderProvider selected = null;
        for (var provider : providers) {
            if (key.equals(provider.format().strip().toLowerCase(Locale.ROOT))) {
                if (selected != null) throw new IllegalStateException("Ambiguous reader: " + key);
                selected = provider;
            }
        }
        if (selected == null) throw new IllegalArgumentException("Unsupported format: " + key);
        return Objects.requireNonNull(selected.create());
    }
}
