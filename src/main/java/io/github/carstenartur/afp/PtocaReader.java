package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/** Initial PTOCA control sequence decoder. Does not resolve fonts or code pages. */
public final class PtocaReader {
    private PtocaReader() {}

    public interface Listener {
        default void textColor(int argb) throws IOException {}
        /** Original CMYK components in byte order C, M, Y, K when the SEC supplies them. */
        default void textColor(int argb,Integer cmyk) throws IOException { textColor(argb); }
        /** Before a control other than TRN. A split code unit must be complete here. */
        default void endTransparentRun() throws IOException {}
        default void variableSpaceIncrement(int coordinate) throws IOException {
            if (coordinate != 0) throw new IOException("Nonzero variable space increment unsupported: " + coordinate);
        }
        default void baselineIncrement(int units) throws IOException { throw new IOException("Unsupported SBI"); }
        default void nextLine() throws IOException { throw new IOException("Unsupported BNL"); }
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
        default void glyphChain(GlyphChain chain) throws IOException {
            throw new IOException("GLC unsupported by listener");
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
        read(payload,listener,null,0);
    }

    /** Logical offset of the control that just emitted ink, across physical PTX fields. */
    interface Trace {
        void painted(int offset, int function);
    }

    /** One pending horizontal run per presentation text object, including across PTX fields. */
    static final class Runs {
        private final java.io.ByteArrayOutputStream text=new java.io.ByteArrayOutputStream();
        private int flags,bidi,start;

        void accept(Listener listener,int offset,int control,int direction,int glyphs,int alternate,byte[] data)
                throws IOException {
            if (data.length==0 || glyphs!=1 || (control&0x78)!=0 || direction!=4 && direction!=5 && direction!=2 && direction!=0x12) {
                flush(listener);
                listener.complexText(control,direction,glyphs,alternate,data);
                if (listener instanceof Trace trace) trace.painted(offset,0x6a);
                return;
            }
            if (flags!=control || bidi!=direction) flush(listener);
            // Do not repair malformed UTF-16 by combining bytes from unrelated sequences.
            java.nio.charset.StandardCharsets.UTF_16BE.newDecoder().decode(java.nio.ByteBuffer.wrap(data));
            if (data.length>65536-text.size()) throw new IOException("Complex text run exceeds 64 KiB");
            if (text.size()==0) start=offset;
            flags=control;
            bidi=direction;
            text.write(data,0,data.length);
        }

        void flush(Listener listener) throws IOException {
            if (text.size()!=0) {
                listener.complexText(flags,bidi,1,0,text.toByteArray());
                if (listener instanceof Trace trace) trace.painted(start,0x6a);
                text.reset();
            }
        }
    }

    static void read(byte[] payload,Listener listener,Runs runs) throws IOException {
        read(payload,listener,runs,0);
    }

    static void read(byte[] payload,Listener listener,Runs runs,int origin) throws IOException {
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
            int at=origin+offset;
            int parameterOffset = offset + 2;
            int parameterLength = length - 2;
            if (runs!=null && function!=0x6a) runs.flush(listener);
            if ((function&0xfe)!=0xda) listener.endTransparentRun();
            switch (function & 0xfe) {
                case 0x80 -> {
                    var color=GocaColor.process(payload,parameterOffset,parameterLength,false);
                    listener.textColor(color.argb(),color.cmyk());
                }
                case 0x74 -> {
                    // AFPC-0009-04 pp. 102–104. Ignore retired PRECSION. The initial
                    // foreground (FFFF default indicator) is FF07 on our white medium.
                    if (parameterLength!=2 && parameterLength!=3) throw new IOException("Invalid STC length");
                    int index=coordinate(payload,parameterOffset,2);
                    listener.textColor(GocaColor.indexed(index==0xffff ? 0xff07 : index).argb(),null);
                }
                case 0xd0 -> {
                    int units=coordinate(payload,parameterOffset,parameterLength);
                    if (units>32767) throw new IOException("Negative baseline increment");
                    listener.baselineIncrement(units);
                }
                case 0xd8 -> {
                    if (parameterLength!=0) throw new IOException("Invalid BNL");
                    listener.nextLine();
                }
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
                case 0x6c -> {
                    offset=GlyphChain.read(payload,offset,listener);
                    if (listener instanceof Trace trace) trace.painted(at,0x6c);
                    chained=false;
                    continue;
                }
                case 0x8a,0x8c,0x8e -> throw new IOException("Glyph group outside GLC");
                case 0x6a -> {
                    if (function!=0x6a || parameterLength!=14 || payload[parameterOffset]!=1)
                        throw new IOException("Invalid UCT header");
                    int size=coordinate(payload,parameterOffset+2,2);
                    if (size>32767 || size>payload.length-offset-length)
                        throw new IOException("Invalid UCT text length");
                    int start=offset+length;
                    int flags=Byte.toUnsignedInt(payload[parameterOffset+4]);
                    int bidi=Byte.toUnsignedInt(payload[parameterOffset+6]);
                    int glyphs=Byte.toUnsignedInt(payload[parameterOffset+7]);
                    int alternate=(short)coordinate(payload,parameterOffset+12,2);
                    var data=Arrays.copyOfRange(payload,start,start+size);
                    if (runs==null) listener.complexText(flags,bidi,glyphs,alternate,data);
                    else runs.accept(listener,at,flags,bidi,glyphs,alternate,data);
                    offset+=size;
                }
                case 0xda -> listener.transparentData(Arrays.copyOfRange(payload, parameterOffset, offset + length));
                default -> listener.unknown(function, Arrays.copyOfRange(payload, parameterOffset, offset + length));
            }
            if (listener instanceof Trace trace && function!=0x6a) trace.painted(at,function&0xfe);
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
