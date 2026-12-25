package io.github.carstenartur.afp;

import java.io.IOException;

/** The stream requests a named font that is absent from the caller's resource library. */
public final class UnresolvedFontException extends IOException {
    private static final long serialVersionUID=1L;
    private final String resourceName;
    public UnresolvedFontException(String resourceName) {
        super("Unresolved coded font: "+resourceName);
        this.resourceName=resourceName;
    }
    public String resourceName() { return resourceName; }
}
