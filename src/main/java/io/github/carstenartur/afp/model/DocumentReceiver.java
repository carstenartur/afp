package io.github.carstenartur.afp.model;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

/** Streaming document events; logical structure is optional and never fabricated. */
public interface DocumentReceiver {
    default void beginDocument() throws IOException {}
    default void semanticNode(SemanticNode node) throws IOException {}
    void page(PageModel page) throws IOException;
    default void endDocument() throws IOException {}
}
