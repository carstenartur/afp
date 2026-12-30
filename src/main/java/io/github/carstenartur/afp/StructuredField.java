package io.github.carstenartur.afp;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;

/** Raw MO:DCA structured field, preserving the flags, reserved bytes and body. */
public record StructuredField(int identifier, int flags, int reserved, byte[] body) {
    private static final byte[] EMPTY_BODY = new byte[0];

    public StructuredField {
        Objects.requireNonNull(body);
        if (identifier < 0 || identifier > 0xffffff || flags < 0 || flags > 255
                || reserved < 0 || reserved > 65535 || body.length > 65527) {
            throw new IllegalArgumentException("Invalid structured field");
        }
        body = body.length == 0 ? EMPTY_BODY : body.clone();
    }

    @Override public byte[] body() { return body.clone(); }

    /** Envelope and logical fields with no marks or geometry of their own. */
    boolean isNonPrinting() {
        return switch (identifier) {
            case 0xd3eeee, 0xd3a090, 0xd3b490, 0xd3a8a5, 0xd3a9a5,
                 0xd3a8a7, 0xd3b2a7, 0xd3a9a7 -> true;
            default -> false;
        };
    }

    /** Physical length including the 5A marker. */
    public int encodedLength() { return 9+body.length; }

    /** Parameter data of this physical field, excluding SFI extension and padding.
     * AFPC-0004-10, pp. 24–25. Segmented fields are not concatenated here. */
    public byte[] payload() throws IOException {
        int start = 0, end = body.length;
        if ((flags & 0x80) != 0) {
            start = end == 0 ? 0 : body[0] & 255;
            if (start == 0 || start > end) throw new IOException("Invalid SFI extension");
        }
        if ((flags & 8) != 0) {
            if (end == start) throw new IOException("Missing structured field padding");
            int n = body[end-1] & 255;
            if (n == 0) {
                if (end-start < 3) throw new IOException("Short padding length");
                n = (body[end-3]&255)*256 + (body[end-2]&255);
                if (n < 3) throw new IOException("Invalid long padding length");
            }
            if (n > end-start) throw new IOException("Padding overlaps introducer");
            end -= n;
        }
        return java.util.Arrays.copyOfRange(body,start,end);
    }

    /** Decode page geometry without exposing the internal mutable array. */
    PageGeometry pageGeometry() throws IOException { return PageGeometry.read(body); }

    /** Reads one field, returning null only at a clean end of stream. */
    public static StructuredField read(InputStream input) throws IOException {
        return read(input, null);
    }

    // Distinguish invalid framing from actual errors in the caller's InputStream.
    @FunctionalInterface interface Framing {
        IOException invalid(int delta, int id, String problem, int actual, int expected);
    }

    static StructuredField read(InputStream input, Framing errors) throws IOException {
        int marker = input.read();
        if (marker == -1) return null;
        if (marker != 0x5a) throw errors == null ? new IOException("Invalid AFP field marker")
                : errors.invalid(0, -2, "Invalid AFP field marker", marker, 90);
        byte[] header = input.readNBytes(8);
        if (header.length != 8) throw errors == null ? new EOFException("Truncated field header")
                : errors.invalid(1+header.length, -2, "Truncated field header", header.length, 8);
        int length = (Byte.toUnsignedInt(header[0]) << 8) | Byte.toUnsignedInt(header[1]);
        int id = (Byte.toUnsignedInt(header[2]) << 16)
                | (Byte.toUnsignedInt(header[3]) << 8) | Byte.toUnsignedInt(header[4]);
        if (length < 8) throw errors == null ? new IOException("Invalid field length")
                : errors.invalid(1, id, "Invalid field length", length, 8);
        byte[] body = length == 8 ? EMPTY_BODY : input.readNBytes(length - 8);
        if (body.length != length - 8) throw errors == null ? new EOFException("Truncated field body")
                : errors.invalid(9+body.length, id, "Truncated field body", body.length, length-8);
        return new StructuredField(id, Byte.toUnsignedInt(header[5]),
                (Byte.toUnsignedInt(header[6]) << 8) | Byte.toUnsignedInt(header[7]), body);
    }

    public void write(OutputStream output) throws IOException {
        int length = body.length + 8;
        output.write(0x5a);
        output.write(length >>> 8); output.write(length);
        output.write(identifier >>> 16); output.write(identifier >>> 8); output.write(identifier);
        output.write(flags); output.write(reserved >>> 8); output.write(reserved);
        output.write(body);
    }
}
