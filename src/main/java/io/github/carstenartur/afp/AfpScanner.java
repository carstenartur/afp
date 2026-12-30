package io.github.carstenartur.afp;

import io.github.carstenartur.afp.internal.ModcaParser;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Streaming inspection, independent of fonts and renderers. Callbacks are provisional
 * until scan returns. Neither recovery nor context repair changes the source fields. */
public final class AfpScanner {
    private AfpScanner() {}
    public enum Mode { STRICT, COMPATIBLE, RECOVERY }
    /** One-based stream ordinals, zero outside a scope. Domains are outermost first. */
    public record Scope(int document, List<Integer> groups, int page, int index, List<Integer> domains) {
        public Scope {
            groups = List.copyOf(groups);
            domains = List.copyOf(domains);
        }
    }
    public record Entry(long offset, long ordinal, Scope scope, StructuredField field) {}
    public record Diagnostic(long offset, long skippedBytes, String message) {}
    @FunctionalInterface public interface Sink { void field(Entry entry) throws IOException; }

    /** STRICT applies the ANTLR document profile and rejects unknown fields.
     * COMPATIBLE preserves physical fields and reports structural issues.
     * RECOVERY additionally searches for a plausible boundary within 64 KiB. */
    public static void scan(InputStream input, Mode mode, Sink sink, Consumer<Diagnostic> report)
            throws IOException {
        Objects.requireNonNull(input);
        var state = new State(Objects.requireNonNull(mode),Objects.requireNonNull(sink),Objects.requireNonNull(report));
        if (mode == Mode.STRICT) {
            new AfpParser().parse(input,new AfpListener() {
                @Override public void field(StructuredField field) {
                    try { state.accept(field); }
                    catch (IOException e) { throw new UncheckedIOException(e); }
                }
            });
        } else if (mode == Mode.COMPATIBLE) {
            for (StructuredField f; (f=StructuredField.read(input))!=null;) state.accept(f);
        } else {
            var in = new BufferedInputStream(input);
            for (StructuredField f; (f=next(in,state))!=null;) state.accept(f);
        }
        state.finish();
    }

    private static final int SEARCH = 65536;

    // Never use exceptions from the caller's stream as a signal to discard bytes.
    private static StructuredField next(BufferedInputStream in, State state) throws IOException {
        in.mark(SEARCH * 2 + 12);
        byte[] window = in.readNBytes(9);
        if (window.length == 0) return null;
        int n = length(window,0);
        if (n != 0) {
            byte[] body = in.readNBytes(n-8);
            if (body.length==n-8) return new StructuredField(id(window,0),window[6]&255,
                    (window[7]&255)*256+(window[8]&255),body);
        }
        in.reset();
        in.mark(2*SEARCH+12);
        window = in.readNBytes(2*SEARCH+10);
        for (int i=1;i<=SEARCH && i+9<=window.length;i++) {
            n=length(window,i);
            if (n==0 || n>32767 || AfpParser.token(id(window,i))==ModcaParser.OTHER) continue;
            int end=i+1+n;
            if (end!=window.length && (end>window.length || length(window,end)==0)) continue;
            in.reset();
            in.skipNBytes(i);
            state.report.accept(new Diagnostic(state.offset,i,"Resynchronized at probable field boundary"));
            state.offset+=i;
            return StructuredField.read(in);
        }
        throw new IOException("No safe AFP boundary within 64 KiB at byte "+state.offset);
    }
    private static int length(byte[] data,int at) {
        if (at+9>data.length || data[at]!=0x5a) return 0;
        int n = (data[at+1]&255)*256+(data[at+2]&255);
        return n>=8 ? n : 0;
    }
    private static int id(byte[] data,int at) {
        return (data[at+3]&255)*65536+(data[at+4]&255)*256+(data[at+5]&255);
    }

    private static final class State {
        private final Mode mode;
        private final Sink sink;
        private final Consumer<Diagnostic> report;
        private final ArrayList<Scope> stack = new ArrayList<>();
        private Scope scope = new Scope(0,List.of(),0,0,List.of());
        private int documents,groups,pages,indexes,continuation;
        private long offset,ordinal;
        private boolean pageEnvironment, descriptor;
        private int fileResources;
        State(Mode mode,Sink sink,Consumer<Diagnostic> report) {
            this.mode=mode;
            this.sink=sink;
            this.report=report;
        }
        void problem(String message) throws IOException {
            report.accept(new Diagnostic(offset,0,message));
            if (mode==Mode.STRICT) throw new IOException(message+" at byte "+offset);
        }
        private void push(int id) throws IOException {
            if (stack.size()>=128) throw new IOException("AFP nesting limit at byte "+offset);
            if (id==0xd3a8af && scope.document()==0) problem("Page outside document");
            if (id==0xd3a8af && scope.page()!=0) problem("Nested page");
            if (id==0xd3a8a8 && scope.document()!=0) problem("Nested document");
            stack.add(scope);
            var domains = new ArrayList<>(scope.domains());
            domains.add(id);
            var path = scope.groups();
            if (id==0xd3a8ad) {
                path = new ArrayList<>(path);
                path.add(++groups);
            }
            scope=new Scope(id==0xd3a8a8 ? ++documents : scope.document(),path,
                    id==0xd3a8af ? ++pages : scope.page(),id==0xd3a8a7 ? ++indexes : scope.index(),domains);
        }
        private void pop() { scope=stack.removeLast(); }
        // Scope checks independent of rendering. These warnings also apply in
        // compatible inspection where ANTLR would otherwise stop on the first error.
        private void checkPosition(int id) throws IOException {
            int parent = stack.isEmpty() ? 0 : scope.domains().getLast();
            switch (id) {
                case 0xd3a8a5 -> { if (ordinal!=0) problem("Late print file wrapper"); }
                case 0xd3a8a7 -> {
                    if (parent!=0 && parent!=0xd3a8a5) problem("Embedded document index");
                }
                case 0xd3b2a7 -> { if (parent!=0xd3a8a7) problem("Index element outside index"); }
                case 0xd3a090 -> {
                    if (parent!=0xd3a8a7 && parent!=0xd3a8ad && !(parent==0xd3a8af && pageEnvironment))
                        problem("Unexpected logical tag position");
                }
                case 0xd3a8c6 -> {
                    if ((parent==0 || parent==0xd3a8a5) && ++fileResources>1)
                        problem("Multiple file resource groups");
                }
                case 0xd3a8af -> { pageEnvironment=false; descriptor=false; }
                case 0xd3a6af -> {
                    if (scope.page()!=0) {
                        if (parent!=0xd3a8c9 || descriptor) problem("Misplaced or duplicate page descriptor");
                        descriptor=true;
                    }
                }
                case 0xd3a9c9 -> { if (scope.page()!=0) pageEnvironment=true; }
                case 0xd3a9af -> {
                    if (!pageEnvironment || !descriptor) problem("Page without active environment or descriptor");
                }
                case 0xd3a67b,0xd3a77b,0xd3ac7b,0xd3ee7b -> {
                    if (parent!=0xd3a87b) problem("IM image field outside image");
                }
                case 0xd3a8d9 -> {
                    if (parent!=0xd3a8a8 && parent!=0xd3a8ad) problem("Resource environment outside document or group");
                }
                default -> { }
            }
        }
        void accept(StructuredField f) throws IOException {
            int id=f.identifier();
            checkPosition(id);
            if (continuation!=0 && continuation!=id) problem("Interrupted segmented field");
            continuation=(f.flags() & 0x20)!=0 ? id : 0;
            if (f.encodedLength()>32768 || (f.flags() & ~0xa8)!=0) problem("Nonstandard field length or flags");
            if ((f.flags()&0x88)!=0) {
                try { f.payload(); } catch (IOException e) { problem(e.getMessage()); }
            }
            boolean closing=false;
            if (AfpParser.token(id)==ModcaParser.OTHER) problem("Unknown structured field "+Integer.toHexString(id));
            else if ((id>>>8)==0xd3a8) push(id);
            else if ((id>>>8)==0xd3a9) {
                int begin=id-256;
                if (!scope.domains().contains(begin)) problem("Unmatched end field "+Integer.toHexString(id));
                else {
                    while (scope.domains().getLast()!=begin) {
                        problem("Unclosed domain "+Integer.toHexString(scope.domains().getLast()));
                        pop();
                    }
                    closing=true;
                }
            } else if (id==0xd3eeee && stack.isEmpty()) problem("NOP outside begin/end domain");
            sink.field(new Entry(offset,++ordinal,scope,f));
            offset+=f.encodedLength();
            if (closing) pop();
        }
        void finish() throws IOException {
            if (continuation!=0) problem("Missing final field segment");
            while (!stack.isEmpty()) {
                problem("Unclosed domain "+Integer.toHexString(scope.domains().getLast()));
                pop();
            }
        }
    }
}
