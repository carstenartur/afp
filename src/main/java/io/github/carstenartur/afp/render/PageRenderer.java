package io.github.carstenartur.afp.render;

import java.io.IOException;

/** Backend-neutral, synchronous page output. The caller owns backend resources. */
@FunctionalInterface
public interface PageRenderer {
    void render(PageModel page) throws IOException;
    static PageRenderer to(io.github.carstenartur.document.Page.Sink sink) {
        return page -> sink.accept(new DocumentPage(page));
    }
}
