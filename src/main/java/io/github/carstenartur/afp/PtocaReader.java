package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/** Initial PTOCA control sequence decoder. Does not resolve fonts or code pages. */
public final class PtocaReader {
    private PtocaReader() {}

    public interface Listener {
        default void absoluteInline(int coordinate) throws IOException {}
        default void relativeInline(int displacement) throws IOException {
            throw new IOException("Relative inline movement unsupported by listener");
        }
        default void absoluteBaseline(int coordinate) throws IOException {}
        default void relativeBaseline(int displacement) throws IOException {
            throw new IOException("Relative baseline movement unsupported by listener");
        }
        default void transparentData(byte[] data) throws IOException {}
        default void unknown(int function, byte[] parameters) throws IOException {
            throw new IOException("Unsupported PTOCA function: " + Integer.toHexString(function));
        }
    }

    /** Decodes a self-contained PTX payload, including chained control sequences. */
    public static void read(byte[] payload, Listener listener) throws IOException {
        Objects.requireNonNull(payload);
        Objects.requireNonNull(listener);
        int offset = 0;
        boolean chained = false;
        while (offset < payload.length) {
            if (!chained) {
                if (payload.length - offset < 2 || payload[offset] != 0x2b
                        || Byte.toUnsignedInt(payload[offset+1]) != 0xd3) {
                    throw new IOException("Missing PTOCA control sequence prefix at " + offset);
                }
                offset += 2;
            }
            if (payload.length - offset < 2) throw new IOException("Truncated PTOCA header");
            int length = Byte.toUnsignedInt(payload[offset]);
            int function = Byte.toUnsignedInt(payload[offset+1]);
            if (length < 2 || length > payload.length - offset) {
                throw new IOException("Invalid PTOCA control sequence length at " + offset);
            }
            byte[] parameters = Arrays.copyOfRange(payload, offset+2, offset+length);
            switch (function & 0xfe) {
                case 0xc6 -> listener.absoluteInline(coordinate(parameters));
                case 0xc8 -> listener.relativeInline((short) coordinate(parameters));
                case 0xd2 -> listener.absoluteBaseline(coordinate(parameters));
                case 0xd4 -> listener.relativeBaseline((short) coordinate(parameters));
                case 0xda -> listener.transparentData(parameters);
                default -> listener.unknown(function, parameters);
            }
            offset += length;
            chained = (function & 1) != 0;
        }
        if (chained) throw new IOException("Unterminated PTOCA chain");
    }

    private static int coordinate(byte[] parameters) throws IOException {
        if (parameters.length != 2) throw new IOException("Invalid PTOCA coordinate length");
        return Byte.toUnsignedInt(parameters[0]) << 8 | Byte.toUnsignedInt(parameters[1]);
    }
}
