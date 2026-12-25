package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.DocumentReaderProvider;

public final class AfpReaderProvider implements DocumentReaderProvider {
    @Override public String format() { return "afp"; }
    @Override public DocumentReader create() { return new AfpPageReader(); }
}
