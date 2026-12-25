package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;

/** Strict initial semantic subset: blank pages with explicit inch-based geometry. */
public final class AfpPageReader implements DocumentReader {
    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        try {
            new AfpParser().parse(input, new AfpListener() {
                private PageModel page;
                private boolean inPage;
                private boolean inEnvironment;
                private boolean environmentSeen;
                @Override public void beginPage() {
                    page = null; inPage = true; inEnvironment = false; environmentSeen = false;
                }
                @Override public void field(StructuredField field) {
                    if (field.flags() != 0) fail("Unsupported structured field flags");
                    switch (field.identifier()) {
                        case 0xd3a8a8, 0xd3a9a8, 0xd3a8ad, 0xd3a9ad, 0xd3a8af, 0xd3a9af, 0xd3eeee -> { }
                        case 0xd3a8c9 -> {
                            if (!inPage || environmentSeen) fail("Unexpected environment group");
                            inEnvironment = true; environmentSeen = true;
                        }
                        case 0xd3a9c9 -> {
                            if (!inEnvironment || page == null) fail("Incomplete environment group");
                            inEnvironment = false;
                        }
                        case 0xd3a6af -> {
                            if (!inEnvironment || page != null) fail("Unexpected page descriptor");
                            byte[] b = field.body();
                            if (b.length != 15 || b[0] != 0 || b[1] != 0) fail("Unsupported page descriptor");
                            int xu = number(b,2,2), yu = number(b,4,2);
                            int x = number(b,6,3), y = number(b,9,3);
                            if (xu == 0 || yu == 0 || x == 0 || y == 0 || x > 0x7fffff || y > 0x7fffff) fail("Invalid page geometry");
                            page = new PageModel(720.0*x/xu,720.0*y/yu,List.of());
                        }
                        default -> fail("Unsupported field: " + Integer.toHexString(field.identifier()));
                    }
                }
                @Override public void endPage() {
                    if (page == null || inEnvironment) fail("Missing page geometry or unclosed environment");
                    try { receiver.render(page); } catch (IOException e) { throw new UncheckedIOException(e); }
                    inPage = false;
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
    }
    private static int number(byte[] bytes,int offset,int length) {
        int value = 0;
        for (int i=0;i<length;i++) value = (value << 8) | Byte.toUnsignedInt(bytes[offset+i]);
        return value;
    }
    private static void fail(String message) { throw new UncheckedIOException(new IOException(message)); }
}
