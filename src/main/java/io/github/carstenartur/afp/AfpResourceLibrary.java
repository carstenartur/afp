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

    /** Each stream must consist entirely of complete resource groups, named resources, form maps, overlays, page segments or standalone FOCA objects.
     * The caller retains ownership of the streams. Decoding uses the receiving document's budget. */
    public static AfpResourceLibrary read(InputStream... sources) throws IOException {
        if (sources.length > 64) throw new IOException("Too many resource files");
        var fields = new ArrayList<StructuredField>();
        var collector = new AfpListener() {
            private int remaining = 32_000_000;
            private boolean grouped, wrapped;
            private byte[] standalone;
            private int endFont;

            @Override public void field(StructuredField field) {
                int id = field.identifier();
                // Give bare FOCA objects the same resource scope as named resources.
                if (!grouped && !wrapped && (id == 0xd3a889 || id == 0xd3a887 || id == 0xd3a88a)) {
                    byte[] body = field.body();
                    if (body.length < 8) throw new UncheckedIOException(new IOException("Missing FOCA name"));
                    standalone = java.util.Arrays.copyOf(body, 8);
                    endFont = id + 0x100;
                    byte[] header = java.util.Arrays.copyOf(standalone, 20);
                    header[10] = 10;
                    header[11] = 0x21;
                    header[12] = (byte)(id == 0xd3a889 ? 0x40 : id == 0xd3a887 ? 0x41 : 0x42);
                    envelope(new StructuredField(0xd3a8ce, 0, 0, header));
                }
                envelope(field);
                if (standalone != null && id == endFont) {
                    envelope(new StructuredField(0xd3a9ce, 0, 0, standalone));
                    standalone = null;
                }
            }

            private void envelope(StructuredField field) {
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
                if ((field.flags()!=0 && field.identifier()!=0xd3eeee) || fields.size() >= 100_000 || (remaining -= field.encodedLength()) < 0)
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
