// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.stream.ImageInputStream;

/** A non-owning byte range. Different ranges share a single seekable ImageIO input. */
final class FieldInput extends InputStream {
    private final ImageInputStream in;
    private final boolean exact;
    private long position;
    private long remaining;

    FieldInput(ImageInputStream in, long start, long length) {
        this.in = in;
        position = start;
        exact = length >= 0;
        remaining = exact ? length : Long.MAX_VALUE - start;
    }

    private boolean ready() throws IOException {
        if (remaining == 0) return false;
        if (in.getStreamPosition() != position) in.seek(position);
        return true;
    }

    @Override public int read() throws IOException {
        if (!ready()) return -1;
        int b = in.read();
        if (b >= 0) { position++; remaining--; }
        else if (exact) throw new EOFException("Truncated AFP range");
        return b;
    }

    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (!ready()) return -1;
        int n = in.read(b, off, (int) Math.min(len, remaining));
        if (n > 0) { position += n; remaining -= n; }
        else if (n == 0 || exact) throw new EOFException("Truncated AFP range");
        return n;
    }
}
