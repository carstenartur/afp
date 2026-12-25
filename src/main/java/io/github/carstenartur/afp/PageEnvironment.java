package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Lifecycle of the supported page environment subset. */
final class PageEnvironment {
    private enum State { OUTSIDE, PAGE, ENVIRONMENT, READY }
    private State state = State.OUTSIDE;
    private PageGeometry geometry;
    private PresentationTextDescriptor textDescriptor;

    void beginPage() {
        state = State.PAGE;
        geometry = null;
        textDescriptor = null;
    }

    void beginEnvironment() {
        if (state != State.PAGE) fail("Unexpected environment group");
        state = State.ENVIRONMENT;
    }

    void descriptor(byte[] body) throws IOException {
        descriptor(new StructuredField(0xd3a6af, 0, 0, body));
    }

    void descriptor(StructuredField field) throws IOException {
        if (state != State.ENVIRONMENT || geometry != null)
            throw new IOException("Unexpected page descriptor");
        geometry = field.pageGeometry();
    }

    void textDescriptor(byte[] body) throws IOException {
        if (!inEnvironment() || textDescriptor != null)
            throw new IOException("Unexpected presentation text descriptor");
        textDescriptor = PresentationTextDescriptor.read(body);
    }

    PageGeometry textGeometry() {
        return textDescriptor == null ? geometry : new PageGeometry(geometry.width(), geometry.height(),
                textDescriptor.inlineScale(), textDescriptor.baselineScale());
    }

    void endEnvironment() {
        if (state != State.ENVIRONMENT || geometry == null)
            fail("Incomplete environment group");
        state = State.READY;
    }

    boolean inEnvironment() { return state == State.ENVIRONMENT; }
    boolean ready() { return state == State.READY; }
    PageGeometry geometry() { return geometry; }

    void endPage() {
        if (!ready()) fail("Missing page geometry or unclosed environment");
        state = State.OUTSIDE;
        geometry = null;
        textDescriptor = null;
    }

    private static void fail(String message) {
        throw new UncheckedIOException(new IOException(message));
    }
}
