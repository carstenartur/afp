package io.github.carstenartur.afp.render;

/** ServiceLoader extension point for independently packaged input formats. */
public interface DocumentReaderProvider {
    String format();
    DocumentReader create();
}
