package io.github.carstenartur.afp;

/** Synchronous structural events, independent of the parser implementation. */
public interface AfpListener {
    default void beginDocument() {}
    default void endDocument() {}
    default void beginPageGroup() {}
    default void endPageGroup() {}
    default void beginPage() {}
    default void endPage() {}
    default void field(StructuredField field) {}
}
