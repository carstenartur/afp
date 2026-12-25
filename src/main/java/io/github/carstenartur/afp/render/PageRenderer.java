package io.github.carstenartur.afp.render;

import java.io.IOException;

/** Backend-neutral, synchronous page output. The caller owns backend resources. */
@FunctionalInterface
public interface PageRenderer {
    void render(PageModel page) throws IOException;
}
