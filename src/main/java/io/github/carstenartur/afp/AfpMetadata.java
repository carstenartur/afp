// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;
import java.util.function.Consumer;

/** Opt-in metadata stream. No metadata is sent to renderers or logged. */
public final class AfpMetadata {
    public enum Source { TLE, IEL, NOP }
    /** An absent name denotes undecoded data. Do not export it by default. */
    public record Item(AfpScanner.Entry entry, Source source, String name, String value, String profile,
                       TagDecoder.Tag tag, DocumentIndex.Element element, String indexName,
                       String documentReference) {
        @Override public String toString() { return source+" at byte "+entry.offset(); }
    }
    @FunctionalInterface public interface Sink {
        void item(Item item) throws IOException;
        /** Previously seen inline group tags, outermost first. Source records are emitted just once. */
        default void page(AfpScanner.Scope page,List<Item> inherited) throws IOException {}
    }

    public static void read(InputStream input,AfpScanner.Mode mode,Charset fallback,
                            Sink sink,Consumer<AfpScanner.Diagnostic> report) throws IOException {
        read(input,mode,fallback,List.of(),sink,report);
    }

    /** Supply fresh decoders per scan. Each matching profile may emit multiple ordered attributes. */
    public static void read(InputStream input,AfpScanner.Mode mode,Charset fallback,List<NopDecoder> profiles,
                            Sink sink,Consumer<AfpScanner.Diagnostic> report) throws IOException {
        var reader = new AfpMetadata(mode,fallback,List.copyOf(profiles),sink,report);
        AfpScanner.scan(input,mode,reader::accept,report);
        reader.finish();
    }

    private final AfpScanner.Mode mode;
    private final Sink sink;
    private final Consumer<AfpScanner.Diagnostic> report;
    private final TagDecoder tags;
    private final List<NopDecoder> profiles;
    private long lastNop;
    private final List<Item> inherited = new ArrayList<>();
    private int inheritedBytes;
    private AfpScanner.Entry first;
    private ByteArrayOutputStream fragments;
    private boolean overflow;
    private AfpMetadata(AfpScanner.Mode mode,Charset fallback,List<NopDecoder> profiles,Sink sink,Consumer<AfpScanner.Diagnostic> report) {
        this.mode=mode;
        this.profiles=profiles;
        this.sink=Objects.requireNonNull(sink);
        this.report=report;
        tags=new TagDecoder(Objects.requireNonNull(fallback));
    }

    private void problem(long offset,String message) throws IOException {
        report.accept(new AfpScanner.Diagnostic(offset,0,message));
        if (mode==AfpScanner.Mode.STRICT) throw new IOException(message+" at byte "+offset);
    }
    private void finish() throws IOException {
        if (first!=null) problem(first.offset(),"Unfinished metadata sequence");
        for (var profile : profiles) {
            try { profile.finish(); }
            catch (IOException bad) { problem(lastNop,"Incomplete NOP profile data"); }
        }
    }

    // The raw scanner always emits each physical fragment. Expose one logical
    // item at its first offset, with a bounded buffer even on corrupt input.
    private void accept(AfpScanner.Entry e) throws IOException {
        StructuredField f=e.field();
        int id=f.identifier();
        if (first!=null && (first.field().identifier()!=id || !first.scope().equals(e.scope()))) {
            problem(first.offset(),"Interrupted metadata sequence");
            first=null;
        }
        if (id==0xd3eeee || id==0xd3a090 || id==0xd3b2a7) {
            if (first!=null || (f.flags()&32)!=0) {
                if (first==null) {
                    first=e;
                    overflow=false;
                    fragments=new ByteArrayOutputStream();
                }
                if (!overflow) {
                    try {
                        byte[] data=f.payload();
                        if (data.length>65527-fragments.size()) overflow=true;
                        else fragments.writeBytes(data);
                    } catch (IOException invalid) { overflow=true; }
                }
                if ((f.flags()&32)!=0) return;
                var start=first;
                first=null;
                if (overflow) {
                    problem(start.offset(),"Invalid or oversized segmented metadata");
                    return;
                }
                e=new AfpScanner.Entry(start.offset(),start.ordinal(),start.scope(),
                        new StructuredField(id,0,0,fragments.toByteArray()));
                fragments=null;
            }
        }
        var scope=e.scope();
        while (!inherited.isEmpty()) {
            var origin=inherited.getLast().entry().scope();
            var path=origin.groups();
            if (origin.document()==scope.document() && path.size()<=scope.groups().size()
                    && scope.groups().subList(0,path.size()).equals(path)) break;
            inheritedBytes-=inherited.removeLast().entry().field().encodedLength();
        }
        if (id==0xd3a8af) sink.page(scope,List.copyOf(inherited));
        Source source=switch (id) {
            case 0xd3eeee -> Source.NOP;
            case 0xd3a090 -> Source.TLE;
            case 0xd3b2a7 -> Source.IEL;
            default -> null;
        };
        TagDecoder.Tag tag;
        try { tag=tags.accept(e); }
        catch (IOException bad) {
            problem(e.offset(),"Invalid logical metadata or character encoding");
            if (source!=null) raw(e,source);
            return;
        }
        if (source==Source.NOP) {
            lastNop=e.offset();
            boolean decoded=false;
            for (var profile : profiles) {
                List<NopDecoder.Value> values;
                try { values=profile.decode(e); }
                catch (IOException bad) {
                    problem(e.offset(),"Invalid NOP profile data");
                    continue;
                }
                for (var value : values) {
                    sink.item(new Item(e,source,value.name(),value.value(),value.profile(),null,null,null,null));
                    decoded=true;
                }
            }
            if (!decoded) raw(e,source);
        }
        if (source==Source.IEL) {
            var element=tags.lastElement();
            if (element!=null) sink.item(new Item(e,source,element.name(),null,null,null,element,
                    tags.indexName(),tags.documentReference()));
            else raw(e,source);
        }
        if (tag==null) return;
        var item=new Item(e,Source.TLE,tag.name(),tag.value(),null,tag,tags.lastElement(),
                tags.indexName(),tags.documentReference());
        sink.item(item);
        if (scope.page()==0 && !scope.groups().isEmpty() && scope.index()==0 && tag.reference()==null) {
            if (inherited.size()>=4096 || inheritedBytes+e.field().encodedLength()>4_194_304)
                throw new IOException("Active logical tag budget exceeded");
            inherited.add(item);
            inheritedBytes+=e.field().encodedLength();
        }
    }

    private void raw(AfpScanner.Entry e,Source source) throws IOException {
        sink.item(new Item(e,source,null,null,null,null,null,null,null));
    }
}
