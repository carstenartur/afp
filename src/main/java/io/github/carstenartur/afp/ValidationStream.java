// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.afp.internal.ModcaParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.antlr.v4.runtime.BailErrorStrategy;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.CommonTokenFactory;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenFactory;
import org.antlr.v4.runtime.TokenSource;
import org.antlr.v4.runtime.UnbufferedTokenStream;
import org.antlr.v4.runtime.misc.ParseCancellationException;

/** One pass over physical records. The grammar consumes logical fields. Never scan
 * through a broken header looking for a marker inside opaque application data. */
final class ValidationStream implements TokenSource {
    private static final String SFI = "AFPC-0004-10, pp. 20-22, Structured Field Introducer";
    private static final String SEGMENT = "AFPC-0004-10, p. 24, Structured Field Segmentation";
    private static final int MAX_SEGMENTS = 4096;
    private static final int MAX_JOINED = 1 << 20;
    private final InputStream input;
    private final AfpScanner.Sink sink;
    private final Consumer<AfpValidator.Issue> output;
    private final int limit;
    private final ValidationDomains domains = new ValidationDomains();
    private final FieldChecks parameters = new FieldChecks();
    private int count;
    private long position;
    long fields;
    boolean complete, truncated;
    private boolean eof;
    private TokenFactory<?> factory = CommonTokenFactory.DEFAULT;

    private record Part(long offset, long ordinal, int header, int start, StructuredField field) {}
    private record Site(long offset, long ordinal, int id, AfpScanner.Scope scope) {}
    private static final class Located extends CommonToken {
        private static final long serialVersionUID = 1L;
        final transient Site site;
        Located(Site site, int type) {
            super(type, type == Token.EOF ? "EOF" : name(site.id));
            this.site = site;
        }
    }

    private static final class Stop extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    ValidationStream(InputStream input, AfpScanner.Sink sink, Consumer<AfpValidator.Issue> output, int limit) {
        this.input = input;
        this.sink = sink;
        this.output = output;
        this.limit = limit;
    }

    static String name(int id) {
        if (id == -1) return "EOF";
        if (id == -2) return "SFI";
        if (id == 0xd3acaf) return "PGP1";
        return ModcaParser.VOCABULARY.getSymbolicName(AfpParser.token(id));
    }

    static String hex(int value) {
        return Integer.toHexString(value | 0x1000000).substring(1).toUpperCase(java.util.Locale.ROOT);
    }

    private void issue(Site site, long at, String code, String actual, String expected,
                       String message, String hint, String reference) {
        var scope = site.scope;
        var path = new StringBuilder("File");
        for (int id : scope.domains()) path.append('/').append(name(id));
        var severity = code.startsWith("AFP-W-") ? AfpValidator.Severity.WARNING : AfpValidator.Severity.ERROR;
        var item = new AfpValidator.Issue(code, severity, message, reference, hint, actual, expected,
                path.toString(), name(site.id), site.id < 0 ? "" : hex(site.id), site.ordinal,
                site.offset, at, scope.document(), scope.page());
        output.accept(item);
        if (limit == 0) {
            if (severity == AfpValidator.Severity.ERROR)
                throw new UncheckedIOException(new IOException(item.describe()));
        } else if (++count >= limit) {
            truncated = true;
            throw new Stop();
        }
    }

    void run() throws IOException {
        try {
            var parser = new ModcaParser(new UnbufferedTokenStream<Token>(this));
            parser.setBuildParseTree(false);
            parser.removeErrorListeners();
            parser.setErrorHandler(new BailErrorStrategy());
            try {
                parser.stream();
            } catch (ParseCancellationException failed) {
                // A failed grammar prediction cannot safely be resumed in a made-up
                // parser state. Subsequent framed records still get all domain, SFI,
                // parameter and reference checks. Never synthesize a field.
                Token bad = parser.getCurrentToken();
                String expected = "a field permitted in this domain";
                if (failed.getCause() instanceof RecognitionException ex) {
                    if (ex.getOffendingToken() != null) bad = ex.getOffendingToken();
                    var tokens = ex.getExpectedTokens();
                    if (tokens != null && !tokens.isNil()) expected = tokens.toString(ModcaParser.VOCABULARY);
                }
                Site site = ((Located)bad).site;
                issue(site, site.offset, "AFP-SYNTAX-001", bad.getText(), expected,
                        "Field sequence outside the supported grammar",
                        "Check the preceding begin/end pair and the field order.",
                        ValidationDomains.reference(site.scope));
                while (!eof) nextToken();
            }
            complete = eof;
        } catch (Stop stopped) {
            complete = false;
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    private IOException framing(int delta, int id, String problem, int actual, int expected) {
        var here = new Site(position, fields + 1, id, domains.scope());
        issue(here, position + delta, "AFP-SFI-001", Integer.toString(actual), Integer.toString(expected),
                problem, "Check the X'5A' marker and declared length. Scanning stopped at this record.", SFI);
        throw new Stop();
    }

    private void envelope(Site s, StructuredField f) {
        if (f.encodedLength() > 32768)
            issue(s, s.offset + 1, "AFP-SFI-002", Integer.toString(f.encodedLength()-1), "8 to 32767",
                    "SFLength exceeds the supported range", "Split the parameter string at a legal boundary.", SFI);
        if ((f.flags() & ~0xa8) != 0)
            issue(s, s.offset + 6, "AFP-SFI-003", Integer.toHexString(f.flags()), "only bits 0, 2 and 4",
                    "Reserved flag bit set", "Clear the unused bits in FlagByte.", SFI);
        if (f.reserved() != 0)
            issue(s, s.offset + 7, "AFP-W-SFI-004", "nonzero", "X'0000'",
                    "Reserved introducer bytes in use", "Keep sequence numbers outside the SFI.", SFI);
        if (AfpParser.token(s.id) == ModcaParser.OTHER)
            issue(s, s.offset + 3, "AFP-ID-001", hex(s.id), "known structured field ID",
                    "Unrecognized identifier", "Verify the class, type and category or inspect in compatible mode.",
                    "AFPC-0004-10, pp. 637-640, Table 53");
    }

    @Override public Token nextToken() {
        try { return read(); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    private Token read() throws IOException {
        var here = new Site(position, fields + 1, -1, domains.scope());
        StructuredField f = pending == null ? StructuredField.read(input, this::framing) : pending;
        pending = null;
        if (f == null) {
            if (!eof) {
                eof = true;
                domains.finish((code, delta, actual, expected, message, hint, ref) ->
                        issue(here, position, code, actual, expected, message, hint, ref));
            }
            return new Located(here, Token.EOF);
        }
        int id = f.identifier();
        List<Part> parts = new ArrayList<>();
        ByteArrayOutputStream joined = null;
        byte[] data;
        boolean damaged = false;
        while (true) {
            long start = position;
            var site = new Site(start, ++fields, id, domains.scope());
            position += f.encodedLength();
            envelope(site, f);
            int header = 9;
            try {
                data = f.payload();
                if ((f.flags() & 0x80) != 0) header += f.body()[0] & 255;
            } catch (IOException invalid) {
                issue(site, start + (invalid.getMessage().contains("extension") ? 9 : f.encodedLength()-1),
                        "AFP-SFI-005", invalid.getMessage(), "valid extension and padding lengths",
                        "Invalid payload boundaries", "Check the prefix and trailing length bytes.",
                        "AFPC-0004-10, pp. 24-25, Structured Field Extension and Padding");
                damaged = true;
                data = new byte[0];
            }
            parts.add(new Part(start, fields, header, joined == null ? 0 : joined.size(), f));
            boolean more = (f.flags() & 32) != 0;
            if (more || joined != null) {
                if (joined == null) joined = new ByteArrayOutputStream();
                if (parts.size() > MAX_SEGMENTS || data.length > MAX_JOINED - joined.size()) {
                    issue(site, start, "AFP-LIMIT-002", "segmented payload exceeds inspection budget",
                            "at most 4096 fragments and 1 MiB", "Logical field limit reached",
                            "Review the segment chain with the physical scanner.", SEGMENT + " (local limit)");
                    throw new Stop();
                }
                joined.write(data, 0, data.length);
            }
            if (!more) break;
            f = StructuredField.read(input, this::framing);
            if (f == null || f.identifier() != id) {
                // Retain a perfectly framed next field, even when it breaks a chain.
                issue(site, start + 6, "AFP-SEG-001", f == null ? "EOF" : name(f.identifier()),
                        name(id), "Missing continuation", "Finish the sequence with SegFlag cleared.", SEGMENT);
                damaged = true;
                pending = f;
                break;
            }
        }
        if (joined != null) data = joined.toByteArray();
        Part first = parts.get(0);
        FieldChecks.Reporter reporter = (code, delta, actual, expected, message, hint, ref) -> {
            Part part = first;
            if (delta >= 0) for (int i = 1; i < parts.size() && parts.get(i).start <= delta; i++) part = parts.get(i);
            var site = new Site(part.offset, part.ordinal, id, domains.scope());
            long at = part.offset + (delta < 0 ? 0 : part.header + delta - part.start);
            issue(site, at, code, actual, expected, message, hint, ref);
        };
        if (id >>> 8 == 0xd3a8 && domains.scope().domains().size() >= 128) {
            reporter.report("AFP-LIMIT-001", -1, "more than 128 domains", "at most 128 nested domains",
                    "Nesting limit reached", "Check for missing end fields.",
                    "AFPC-0004-10, p. 75, object structures (local limit)");
            throw new Stop();
        }
        domains.enter(id, data, reporter);
        var scope = domains.scope();
        if (!damaged) parameters.accept(id, data, scope, reporter);
        if (sink != null) for (Part part : parts)
            sink.field(new AfpScanner.Entry(part.offset, part.ordinal, scope, part.field));
        domains.leave(id);
        return new Located(new Site(first.offset, first.ordinal, id, scope), AfpParser.token(id));
    }

    private StructuredField pending;

    @Override public int getLine() { return 1; }
    @Override public int getCharPositionInLine() { return -1; }
    @Override public CharStream getInputStream() { return null; }
    @Override public String getSourceName() { return "AFP"; }
    @Override public TokenFactory<?> getTokenFactory() { return factory; }
    @Override public void setTokenFactory(TokenFactory<?> value) { factory = value; }
}
