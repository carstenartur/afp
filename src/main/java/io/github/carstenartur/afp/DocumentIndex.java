// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.Objects;

/** MO:DCA document indexes, AFPC-0004-10 pp. 126, 176, 197–198, 381 and 399–401. */
public final class DocumentIndex {
    private DocumentIndex() {}

    /** Offsets are relative to the BDT. A null byteOffset means an external object.
     * Optional references and numbers may be absent. No offset is dereferenced. */
    public record Element(String name, TagDecoder.Reference reference, BigInteger byteOffset,
                          BigInteger byteExtent, BigInteger fieldOffset, BigInteger fieldExtent,
                          String mediumMap) {}

    /** Decode the parameter data of one IEL. */
    public static Element decode(byte[] payload, Charset fallback) throws IOException {
        var t = new TagDecoder.Triplets(payload, 0, fallback);
        String name = null, medium = null;
        TagDecoder.Reference ref = null;
        BigInteger byteOffset = null, byteExtent = null, fieldOffset = null, fieldExtent = null;
        boolean offsetSeen = false, fieldSeen = false;
        while (t.next()) {
            switch (t.id) {
                case 0x02 -> {
                    switch (t.nameType()) {
                        case 0xca -> name = t.name(name);
                        case 0x0d, 0x87 -> ref = t.reference(ref);
                        case 0x8d -> medium = t.name(medium);
                        default -> { }
                    }
                }
                case 0x2d -> {
                    byteOffset = number(t, offsetSeen, true);
                    offsetSeen = true;
                }
                case 0x57 -> byteExtent = number(t, byteExtent != null, false);
                case 0x58 -> {
                    fieldOffset = number(t, fieldSeen, true);
                    fieldSeen = true;
                }
                case 0x59 -> fieldExtent = number(t, fieldExtent != null, false);
                default -> { }
            }
        }
        if (name == null || !offsetSeen) throw new IOException("Incomplete index element");
        return new Element(name, ref, byteOffset, byteExtent, fieldOffset, fieldExtent, medium);
    }

    private static BigInteger number(TagDecoder.Triplets t, boolean repeated, boolean offset)
            throws IOException {
        if (repeated || (t.size != 6 && t.size != 10)) throw new IOException("Invalid index position");
        long low = Integer.toUnsignedLong(t.data.getInt(t.at + 2));
        if (t.size == 6) return offset && low == 0xffff_ffffL ? null : BigInteger.valueOf(low);
        // Each word is big endian, with the optional high word following the low one.
        long high = Integer.toUnsignedLong(t.data.getInt(t.at + 6));
        return BigInteger.valueOf(high).shiftLeft(32).add(BigInteger.valueOf(low));
    }

    record Header(String name, String document, Charset charset, Charset nameCharset) {
        void checkEnd(byte[] end) throws IOException {
            if (end.length == 0) return;
            var closing = header(end, nameCharset);
            if (closing.name != null && !Objects.equals(name, closing.name))
                throw new IOException("Mismatched index name");
        }
    }

    static Header header(byte[] data, Charset inherited) throws IOException {
        if (data.length > 0 && data.length < 8) throw new IOException("Truncated index name");
        var t = new TagDecoder.Triplets(data, 8, inherited);
        String name = null, document = null;
        while (t.next()) {
            if (t.id == 0x02) {
                switch (t.nameType()) {
                    case 0x01 -> name = t.name(name);
                    case 0x83 -> document = t.name(document);
                    default -> { }
                }
            }
        }
        var nameCharset = t.first == null ? inherited : t.first;
        if (name == null && data.length >= 8 && (data[0] != -1 || data[1] != -1)) {
            if (nameCharset == null) throw new IOException("Unknown index name encoding");
            name = nameCharset.newDecoder().decode(ByteBuffer.wrap(data, 0, 8)).toString();
        }
        return new Header(name, document, t.charset, nameCharset);
    }
}
