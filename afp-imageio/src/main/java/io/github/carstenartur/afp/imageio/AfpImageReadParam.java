// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.desktop.DocumentReadParam;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.Objects;

/** Explicit overrides for producer fonts, process colours and external resources. */
public final class AfpImageReadParam extends DocumentReadParam {
    private static final AfpPageReader DEFAULT = new AfpPageReader(
            new FontResource("Monospaced", Charset.forName("IBM500"), 10, Map.of()),
            Map.of(), Map.of(), new DocumentLimits(100_000_000L, 160_000_000L));
    private AfpPageReader reader = DEFAULT;
    private AfpResourceLibrary library = AfpResourceLibrary.EMPTY;

    boolean customReader() { return reader != DEFAULT; }
    public AfpPageReader getPageReader() { return reader; }
    public void setPageReader(AfpPageReader reader) { this.reader = Objects.requireNonNull(reader); }
    public AfpResourceLibrary getResources() { return library; }
    public void setResources(AfpResourceLibrary library) { this.library = Objects.requireNonNull(library); }
}
