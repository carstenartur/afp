// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.util.ArrayDeque;
import java.util.Objects;

/**
 * MO:DCA AFPC-0004-10, pp. 62–65, 342–343, 348–351, 382 and 425.
 * Use a fresh decoder per stream. Names and values can contain personal data.
 */
public final class TagDecoder {
    public enum Kind { PAGE, PAGE_GROUP }
    public record Reference(Kind kind, String name) {}
    public record Qualifier(int sequence, int level) {}

    /** A null value means an unassigned attribute. Other optional components are null if absent. */
    public record Tag(String name, String value, Reference reference, String process,
                      Qualifier qualifier, Charset valueCharset) {}

    private static final int BDI = 0xd3a8a7, EDI = 0xd3a9a7;
    private record Frame(int depth, int begin, Charset charset) {}
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private final Charset fallback;
    private DocumentIndex.Header index;
    private DocumentIndex.Element last;

    public TagDecoder(Charset fallback) {
        this.fallback = Objects.requireNonNull(fallback);
    }

    /** Inherited encoding for the next field, null after an invalid envelope override. */
    public Charset currentCharset() {
        return frames.isEmpty() ? fallback : frames.element().charset;
    }

    public String indexName() { return index == null ? null : index.name(); }
    public String documentReference() { return index == null ? null : index.document(); }
    public DocumentIndex.Element lastElement() { return last; }

    private void leave() {
        if (frames.pop().begin == BDI) {
            index = null;
            last = null;
        }
    }

    /** Supply all scanner entries in sequence. Returns a tag for TLE, otherwise null.
     * A TLE in an index inherits the most recent IEL target unless it states its own. */
    public Tag accept(AfpScanner.Entry entry) throws IOException {
        var field = entry.field();
        int id = field.identifier();
        var domains = entry.scope().domains();
        int depth = domains.size();
        // Compatible scanning may have closed a domain without a physical end field.
        while (!frames.isEmpty() && (frames.element().depth > depth
                || domains.get(frames.element().depth - 1) != frames.element().begin)) leave();
        switch (id) {
            case 0xd3a8a5, 0xd3a8a8, 0xd3a8ad, 0xd3a8af, BDI -> {
                if (depth == 0 || domains.getLast() != id) throw new IOException("Missing begin scope");
                var charset = currentCharset();
                try {
                    if (id == BDI) {
                        index = null;
                        last = null;
                        index = DocumentIndex.header(field.payload(), charset);
                        charset = index.charset();
                    } else {
                        byte[] data = field.payload();
                        // BDT has two additional reserved bytes after its positional name.
                        var t = new Triplets(data, id == 0xd3a8a8 ? 10 : 8, charset);
                        while (t.next()) charset = t.charset;
                    }
                } catch (IOException e) {
                    // A client continuing after this error must not decode children with
                    // a stale default. Only an explicit, supported override can restore it.
                    frames.push(new Frame(depth, id, null));
                    throw e;
                }
                frames.push(new Frame(depth, id, charset));
            }
            case 0xd3a9a5, 0xd3a9a8, 0xd3a9ad, 0xd3a9af, EDI -> {
                if (frames.isEmpty() || frames.element().begin != id - 0x100) break;
                try {
                    if (id == EDI && index != null) index.checkEnd(field.payload());
                } finally {
                    leave();
                }
            }
            case 0xd3b2a7 -> {
                last = null;
                if (index == null) throw new IOException("IEL outside index");
                last = DocumentIndex.decode(field.payload(), currentCharset());
            }
            case 0xd3a090 -> {
                if (entry.scope().index() != 0 && index == null) throw new IOException("Invalid index envelope");
                var tag = decode(field.payload(), currentCharset());
                if (tag.reference == null && last != null)
                    return new Tag(tag.name, tag.value, last.reference(), tag.process, tag.qualifier, tag.valueCharset);
                return tag;
            }
            default -> { }
        }
        return null;
    }

    /** Decode a single TLE parameter string, with no inherited index reference. */
    public static Tag decode(byte[] payload, Charset fallback) throws IOException {
        var t = new Triplets(payload, 0, fallback);
        String name = null, value = null, process = null;
        Reference reference = null;
        Qualifier qualifier = null;
        Charset valueCharset = null;
        while (t.next()) {
            switch (t.id) {
                case 0x02 -> {
                    switch (t.nameType()) {
                        case 0x0b -> name = t.name(name);
                        case 0x0c -> process = t.name(process);
                        case 0x0d, 0x87 -> reference = t.reference(reference);
                        default -> { }
                    }
                }
                case 0x36 -> {
                    if (t.size < 4 || valueCharset != null || t.charset == null) throw new IOException("Invalid attribute value");
                    valueCharset = t.charset;
                    if (t.size > 4) value = t.string();
                }
                case 0x80 -> {
                    if (t.size != 10 || qualifier != null) throw new IOException("Invalid attribute qualifier");
                    int sequence = t.data.getInt(t.at + 2), level = t.data.getInt(t.at + 6);
                    if (sequence < 0 || level < 0) throw new IOException("Invalid qualifier range");
                    qualifier = new Qualifier(sequence, level);
                }
                default -> { }
            }
        }
        if (name == null || valueCharset == null) throw new IOException("Incomplete TLE");
        return new Tag(name, value, reference, process, qualifier, valueCharset);
    }

    /**
     * Track declared code pages without decoding unrelated metadata. Strict field
     * readers can compare the original context with one omitting file or group
     * wrappers. Retain the unspecified fallback until an actual edit needs it.
     */
    static final class Encodings {
        private record Declaration(int wrapper,int codePage) {}
        private final ArrayDeque<Declaration> stack=new ArrayDeque<>();

        void field(StructuredField field) throws IOException {
            int id=field.identifier();
            switch (id) {
                case 0xd3a8a5,0xd3a8a8,0xd3a8ad,0xd3a8af -> {
                    if ((field.flags()&32)!=0) throw new IOException("Segmented encoding envelope");
                    byte[] data=field.payload();
                    int codePage=-1;
                    for (int p=id==0xd3a8a8 ? 10 : 8;p<data.length;) {
                        int n=data[p]&255;
                        if (n<2 || n>data.length-p) throw new IOException("Invalid envelope triplet");
                        if (data[p+1]==1) {
                            if (n!=6) throw new IOException("Invalid envelope character set");
                            codePage=FontTriplets.u16(data,p+4);
                        }
                        p+=n;
                    }
                    stack.push(new Declaration(id,codePage));
                }
                case 0xd3a9a5,0xd3a9a8,0xd3a9ad,0xd3a9af -> {
                    if (stack.isEmpty() || stack.pop().wrapper()!=id-0x100)
                        throw new IOException("Mismatched encoding envelope");
                }
                default -> { }
            }
        }

        private int effective(boolean file,boolean groups) {
            for (var item:stack) {
                if (!file && item.wrapper()==0xd3a8a5 || !groups && item.wrapper()==0xd3a8ad) continue;
                if (item.codePage()>=0) return item.codePage();
            }
            return -1;
        }

        Charset current(Charset fallback) throws IOException {
            int cp=effective(true,true);
            return cp<0 ? fallback : Triplets.codePage(cp);
        }

        boolean changes(boolean singlePage) {
            return effective(true,true)!=effective(false,!singlePage);
        }
    }

    /** Shared bounded cursor. The most recent CGCSGID applies to subsequent CHAR data. */
    static final class Triplets {
        final ByteBuffer data;
        int at, id, size;
        Charset charset, first;

        Triplets(byte[] payload, int start, Charset charset) {
            this.data = ByteBuffer.wrap(payload);
            this.at = start;
            this.charset = charset;
        }

        boolean next() throws IOException {
            at += size;
            if (at >= data.limit()) return false;
            size = data.get(at) & 255;
            if (size < 3 || size == 255 || size > data.limit() - at)
                throw new IOException("Invalid metadata triplet length");
            id = data.get(at + 1) & 255;
            if (id == 1) {
                if (size != 6) throw new IOException("Invalid character set triplet");
                int cp = data.getShort(at + 4) & 65535;
                charset = codePage(cp);
                if (first == null) first = charset;
            }
            return true;
        }

        private static Charset codePage(int cp) throws IOException {
            try {
                return switch (cp) {
                    case 37 -> Charset.forName("IBM037");
                    case 367 -> StandardCharsets.US_ASCII;
                    case 819 -> StandardCharsets.ISO_8859_1;
                    case 1200, 13488 -> StandardCharsets.UTF_16BE;
                    case 1208 -> StandardCharsets.UTF_8;
                    case 1250, 1251, 1252, 1253, 1254, 1255, 1256, 1257, 1258 -> Charset.forName("windows-" + cp);
                    default -> Charset.forName("IBM" + cp);
                };
            } catch (UnsupportedCharsetException e) {
                throw new IOException("Unsupported metadata code page " + cp, e);
            }
        }

        int nameType() throws IOException {
            if (size < 5) throw new IOException("Short fully qualified name");
            return data.get(at + 2) & 255;
        }

        String name(String previous) throws IOException {
            if (previous != null) throw new IOException("Repeated fully qualified name");
            if (data.get(at + 3) != 0) throw new IOException("Expected character name");
            return string();
        }

        Reference reference(Reference previous) throws IOException {
            if (previous != null) throw new IOException("Ambiguous page or group reference");
            return new Reference(nameType() == 0x87 ? Kind.PAGE : Kind.PAGE_GROUP, name(null));
        }

        String string() throws IOException {
            if (charset == null) throw new IOException("Unknown metadata encoding");
            return charset.newDecoder().decode(data.slice(at + 4, size - 4)).toString();
        }
    }
}
