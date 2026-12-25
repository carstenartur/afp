package io.github.carstenartur.afp.model;

import java.io.IOException;
import java.io.InputStream;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageRenderer;

/** Reader supporting optional logical structure as well as resolved pages. */
@FunctionalInterface
public interface SemanticDocumentReader extends DocumentReader {
    void readDocument(InputStream input, DocumentReceiver receiver) throws IOException;

    @Override default void read(InputStream input, PageRenderer receiver) throws IOException {
        readDocument(input, receiver::render);
    }
}
