package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;

/** Reads a bounded CPC/CPI field sequence, not a complete FOCA resource envelope. */
public final class FocaCodePageFields {
    private FocaCodePageFields() {}

    public static FocaCodePageResource read(InputStream input) throws IOException {
        var builder = new FocaCodePageResource.Builder();
        new AfpParser().parseCodePageFields(input, new AfpListener() {
            private int count;
            @Override public void field(StructuredField field) {
                try {
                    if (++count > 257) throw new IOException("Too many code page fields");
                    if (field.flags() != 0) throw new IOException("Unsupported code page field flags");
                    switch (field.identifier()) {
                        case 0xd3a787 -> builder.control(field.body());
                        case 0xd38c87 -> builder.index(field.body());
                        default -> throw new IOException("Unsupported code page field");
                    }
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        });
        return builder.finish();
    }
}
