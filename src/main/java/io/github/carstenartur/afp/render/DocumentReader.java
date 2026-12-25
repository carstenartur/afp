package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.io.InputStream;

/** Format-independent input adapter. Does not close the caller-owned input. */
@FunctionalInterface
public interface DocumentReader {
    /** Emits resolved pages in document order; failures may follow partial output. */
    void read(InputStream input, PageRenderer receiver) throws IOException;
}
