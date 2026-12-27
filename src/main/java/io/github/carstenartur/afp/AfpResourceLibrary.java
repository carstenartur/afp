package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Immutable caller-supplied AFP resources. No name is interpreted as a path or URL. */
public final class AfpResourceLibrary {
    public static final AfpResourceLibrary EMPTY = new AfpResourceLibrary(List.of());
    private final List<StructuredField> fields;

    private AfpResourceLibrary(List<StructuredField> fields) {
        this.fields = List.copyOf(fields);
    }

    /** Each stream must consist entirely of complete resource groups, named resources, overlays or page segments.
     * The caller retains ownership of the streams. Decoding uses the receiving document's budget. */
    public static AfpResourceLibrary read(InputStream... sources) throws IOException {
        if (sources.length > 64) throw new IOException("Too many resource files");
        var fields = new ArrayList<StructuredField>();
        var collector = new AfpListener() {
            private int remaining = 32_000_000;
            private boolean grouped, wrapped;

            @Override public void field(StructuredField field) {
                int id = field.identifier();
                if (id == 0xd3a8c6) grouped = true;
                if (id == 0xd3a8ce && !grouped) {
                    wrapped = true;
                    append(new StructuredField(0xd3a8c6,0,0,new byte[8]));
                }
                append(field);
                if (id == 0xd3a9ce && wrapped) {
                    append(new StructuredField(0xd3a9c6,0,0,new byte[8]));
                    wrapped = false;
                }
                if (id == 0xd3a9c6) grouped = false;
            }

            private void append(StructuredField field) {
                if (field.flags()!=0 || fields.size() >= 100_000 || (remaining -= field.encodedLength()) < 0)
                    throw new UncheckedIOException(new IOException("Resource library limit or unsupported flags"));
                fields.add(field);
            }
        };
        for (var source : sources) new AfpParser().parseLibrary(source, collector);
        return new AfpResourceLibrary(fields);
    }

    void apply(AfpListener listener) throws IOException {
        try { fields.forEach(listener::field); }
        catch (UncheckedIOException e) { throw e.getCause(); }
    }
}
