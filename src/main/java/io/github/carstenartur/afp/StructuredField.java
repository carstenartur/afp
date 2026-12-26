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

    int encodedLength() { return 9+body.length; }

    /** Decode page geometry without exposing the internal mutable array. */
    PageGeometry pageGeometry() throws IOException { return PageGeometry.read(body); }

    /** Reads one field, returning null only at a clean end of stream. */
    public static StructuredField read(InputStream input) throws IOException {
        int marker = input.read();
        if (marker == -1) return null;
        if (marker != 0x5a) throw new IOException("Invalid AFP field marker");
        byte[] header = input.readNBytes(8);
        if (header.length != 8) throw new EOFException("Truncated field header");
        int length = (Byte.toUnsignedInt(header[0]) << 8) | Byte.toUnsignedInt(header[1]);
        if (length < 8) throw new IOException("Invalid field length");
        byte[] body = length == 8 ? EMPTY_BODY : input.readNBytes(length - 8);
        if (body.length != length - 8) throw new EOFException("Truncated field body");
        int id = (Byte.toUnsignedInt(header[2]) << 16)
                | (Byte.toUnsignedInt(header[3]) << 8) | Byte.toUnsignedInt(header[4]);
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
