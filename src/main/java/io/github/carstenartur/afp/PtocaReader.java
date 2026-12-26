package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/** Initial PTOCA control sequence decoder. Does not resolve fonts or code pages. */
public final class PtocaReader {
    private PtocaReader() {}

    public interface Listener {
        default void variableSpaceIncrement(int coordinate) throws IOException {
            if (coordinate != 0) throw new IOException("Nonzero variable space increment unsupported: " + coordinate);
        }
        default void inlineMargin(int coordinate) throws IOException {
            throw new IOException("Inline margin unsupported by listener");
        }
        default void absoluteInline(int coordinate) throws IOException {}
        default void relativeInline(int displacement) throws IOException {
            throw new IOException("Relative inline movement unsupported by listener");
        }
        default void absoluteBaseline(int coordinate) throws IOException {}
        default void relativeBaseline(int displacement) throws IOException {
            throw new IOException("Relative baseline movement unsupported by listener");
        }
        /** Angles in arc minutes, clockwise from the object X axis. */
        default void textOrientation(int inlineAngle, int baselineAngle) throws IOException {
            throw new IOException("Text orientation unsupported by listener");
        }
        default void selectFont(int localId) throws IOException {
            throw new IOException("Local font selection unsupported by listener");
        }
        /** Draws a rule without changing the presentation position. Width is in measurement units. */
        default void rule(boolean inline, int length, double width) throws IOException {
            throw new IOException("Rule drawing unsupported by listener");
        }
        default void complexText(int flags,int bidi,int glyphs,int alternate,byte[] data) throws IOException {
            throw new IOException("Unicode complex text unsupported by listener");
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
            int parameterOffset = offset + 2;
            int parameterLength = length - 2;
            switch (function & 0xfe) {
                case 0xc0 -> listener.inlineMargin(coordinate(payload, parameterOffset, parameterLength));
                case 0xc4 -> listener.variableSpaceIncrement(coordinate(payload, parameterOffset, parameterLength));
                case 0xf8 -> { /* NOP: parameter data is ignored by definition. */ }
                case 0xc6 -> listener.absoluteInline(coordinate(payload, parameterOffset, parameterLength));
                case 0xc8 -> listener.relativeInline((short) coordinate(payload, parameterOffset, parameterLength));
                case 0xd2 -> listener.absoluteBaseline(coordinate(payload, parameterOffset, parameterLength));
                case 0xd4 -> listener.relativeBaseline((short) coordinate(payload, parameterOffset, parameterLength));
                case 0xf6 -> {
                    if (parameterLength != 4) throw new IOException("Invalid STO length");
                    listener.textOrientation(angle(payload,parameterOffset),angle(payload,parameterOffset+2));
                }
                case 0xf0 -> {
                    if (parameterLength != 1) throw new IOException("Invalid SCFL length");
                    listener.selectFont(Byte.toUnsignedInt(payload[parameterOffset]));
                }
                case 0xe4, 0xe6 -> {
                    // PTOCA DIR/DBR: signed length, signed integral width plus fractional byte.
                    if (parameterLength != 5) throw new IOException("Explicit rule width required");
                    int ruleLength = (short) coordinate(payload, parameterOffset, 2);
                    int wholeWidth = (short) coordinate(payload, parameterOffset + 2, 2);
                    double width = wholeWidth + Byte.toUnsignedInt(payload[parameterOffset + 4]) / 256.0;
                    listener.rule((function & 0xfe) == 0xe4, ruleLength, width);
                }
                case 0x6a -> {
                    if (function!=0x6a || parameterLength!=14 || payload[parameterOffset]!=1)
                        throw new IOException("Invalid UCT header");
                    int size=coordinate(payload,parameterOffset+2,2);
                    if (size>32767 || size>payload.length-offset-length)
                        throw new IOException("Invalid UCT text length");
                    int start=offset+length;
                    listener.complexText(Byte.toUnsignedInt(payload[parameterOffset+4]),
                            Byte.toUnsignedInt(payload[parameterOffset+6]),
                            Byte.toUnsignedInt(payload[parameterOffset+7]),
                            (short)coordinate(payload,parameterOffset+12,2),
                            Arrays.copyOfRange(payload,start,start+size));
                    offset+=size;
                }
                case 0xda -> listener.transparentData(Arrays.copyOfRange(payload, parameterOffset, offset + length));
                default -> listener.unknown(function, Arrays.copyOfRange(payload, parameterOffset, offset + length));
            }
            offset += length;
            chained = (function & 1) != 0;
        }
        if (chained) throw new IOException("Unterminated PTOCA chain");
    }

    private static int angle(byte[] bytes,int offset) throws IOException {
        int raw = Byte.toUnsignedInt(bytes[offset]) << 8 | Byte.toUnsignedInt(bytes[offset+1]);
        int degrees = raw >>> 7;
        int minutes = (raw >>> 1) & 63;
        if ((raw & 1) != 0 || degrees >= 360 || minutes >= 60) throw new IOException("Invalid STO angle");
        return degrees*60+minutes;
    }

    private static int coordinate(byte[] payload, int parameterOffset, int parameterLength) throws IOException {
        if (parameterLength != 2) throw new IOException("Invalid PTOCA coordinate length");
        return Byte.toUnsignedInt(payload[parameterOffset]) << 8 | Byte.toUnsignedInt(payload[parameterOffset + 1]);
    }
}
