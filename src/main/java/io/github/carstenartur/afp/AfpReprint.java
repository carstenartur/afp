// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/**
 * Index a stable local job by logical page and outermost named group. Selection is explicit:
 * group numbers are the scanner's ordinals (including any intervening nested groups).
 * A single page deliberately omits all group-level metadata.
 */
public final class AfpReprint {
    final Path source;
    final AfpResourceLibrary library;
    private final Map<Integer,Part> groups = new LinkedHashMap<>();
    private final List<Part> pages = new ArrayList<>(), documents = new ArrayList<>();
    private long resourcesStart,resourcesEnd;
    private byte[] digest;
    private int headerBudget = 8_000_000;

    public static AfpReprint open(Path source) throws IOException {
        return open(source,AfpResourceLibrary.EMPTY);
    }

    public static AfpReprint open(Path source,AfpResourceLibrary library) throws IOException {
        return new AfpReprint(source,library);
    }

    private AfpReprint(Path source,AfpResourceLibrary library) throws IOException {
        this.source=source;
        this.library=Objects.requireNonNull(library);
        try (var in=AfpGroups.open(source)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,new Index(),warning -> {});
            digest=in.getMessageDigest().digest();
        }
        if (pages.isEmpty()) throw new IOException("No pages to reprint");
    }

    public List<Part> documents() { return List.copyOf(documents); }

    /** Retain all document contents in input order. File wrappers and their comments are excluded. */
    public static AfpWriter.Receipt merge(Path output,AfpReprint... jobs) throws IOException {
        return write(output,Arrays.stream(jobs).flatMap(job -> job.documents.stream()).toList());
    }

    /** Write in caller order. Each part starts a fresh document and therefore a fresh sheet. */
    public static AfpWriter.Receipt write(Path output,List<Part> order) throws IOException {
        var fallback=new io.github.carstenartur.afp.model.FontResource("Monospaced",
                java.nio.charset.Charset.forName("IBM500"),10,Map.of());
        return write(output,order,new AfpPageReader(fallback),96);
    }

    public static AfpWriter.Receipt write(Path output,List<Part> order,AfpPageReader reader,int dpi) throws IOException {
        var parts=List.copyOf(order);
        var required=resolve(parts);
        return AfpWriter.publish(output,writer -> {
            for (var field:required) writer.write(field);
            for (var part:parts) part.emit(writer::write);
        },staged -> AfpProof.check(staged,parts,required,reader,dpi));
    }

    /** Independently replay the specified selection against an existing output file. */
    public static AfpProof verify(Path output,List<Part> order,AfpPageReader reader,int dpi) throws IOException {
        var parts=List.copyOf(order);
        return AfpProof.check(output,parts,resolve(parts),reader,dpi);
    }

    private static List<StructuredField> resolve(List<Part> parts) throws IOException {
        if (parts.isEmpty() || parts.size()>100_000) throw new IllegalArgumentException("Invalid selection size");
        var byJob=new LinkedHashMap<AfpReprint,List<Part>>();
        int remaining=100_000;
        for (var part:parts) {
            if ((remaining-=part.last-part.first+1)<0) throw new IOException("Reprint page limit");
            byJob.computeIfAbsent(part.job(),ignored -> new ArrayList<>()).add(part);
        }
        if (byJob.size()>64) throw new IOException("Too many reprint inputs");
        var union=new ResourceUnion();
        for (var entry:byJob.entrySet()) {
            var set=entry.getKey().resources();
            for (var part:entry.getValue()) part.emit(set::accept);
            union.add(set.required());
        }
        return union.finish();
    }

    public int pages() { return pages.size(); }
    public List<Integer> groups() { return List.copyOf(groups.keySet()); }
    public Part page(int number) {
        if (number<1 || number>pages.size()) throw new IllegalArgumentException("Invalid page ordinal");
        return pages.get(number-1);
    }
    public Part group(int number) {
        var part=groups.get(number);
        if (part==null) throw new IllegalArgumentException("Expected an outer group ordinal");
        return part;
    }

    static final class Document {
        final StructuredField begin;
        StructuredField end;
        Document(StructuredField begin) { this.begin=begin; }
    }

    /** A byte range borrowed from the indexed file. */
    public final class Part {
        private final Document document;
        private final StructuredField medium;
        private final long start,end;
        private final int first,last;
        private final byte[] fingerprint;
        private final boolean losesEncoding;

        private Part(Document document,StructuredField medium,long start,long end,int first,int last,byte[] fingerprint,boolean losesEncoding) {
            this.document=document;
            this.medium=medium;
            this.start=start;
            this.end=end;
            this.first=first;
            this.last=last;
            this.fingerprint=fingerprint;
            this.losesEncoding=losesEncoding;
        }

        public int firstPage() { return first; }
        public int lastPage() { return last; }
        AfpReprint job() { return AfpReprint.this; }

        public AfpWriter.Receipt write(Path output) throws IOException {
            return AfpReprint.write(output,List.of(this));
        }

        void emit(Receiver sink) throws IOException {
            if (losesEncoding) throw new IOException("Selection would change the inherited TLE code page");
            sink.field(document.begin);
            if (medium!=null) sink.field(medium);
            try (var channel=FileChannel.open(source)) {
                channel.position(start);
                try (var in=new DigestInputStream(new BufferedInputStream(Channels.newInputStream(channel)),AfpGroups.sha256())) {
                    for (long left=end-start;left>0;) {
                        var f=StructuredField.read(in);
                        if (f==null || (left-=f.encodedLength())<0) throw new IOException("Changed AFP range");
                        sink.field(f);
                    }
                    if (!Arrays.equals(fingerprint,in.getMessageDigest().digest())) throw new IOException("Changed AFP fields");
                }
            }
            sink.field(document.end);
        }
    }

    @FunctionalInterface interface Receiver { void field(StructuredField field) throws IOException; }

    void unchanged() throws IOException {
        try (var in=AfpGroups.open(source)) {
            in.transferTo(OutputStream.nullOutputStream());
            AfpResources.check(in,digest);
        }
    }

    AfpResourceSet resources() throws IOException {
        var set=new AfpResourceSet();
        set.add(library);
        if (resourcesEnd>0) try (var in=new BufferedInputStream(Files.newInputStream(source))) {
            in.skipNBytes(resourcesStart);
            for (long pos=resourcesStart;pos<resourcesEnd;) {
                var f=StructuredField.read(in);
                if (f==null || (pos+=f.encodedLength())>resourcesEnd) throw new IOException("Changed resource group");
                set.accept(f);
            }
        }
        return set;
    }

    // MO:DCA Fig. 23–28. Keep the two open digests, never the pages or the recipient payloads.
    private final class Index implements AfpScanner.Sink {
        private Document document;
        private StructuredField medium;
        private Range body,group,page;
        private final TagDecoder.Encodings encodings=new TagDecoder.Encodings();
        private ByteArrayOutputStream tagFragments;

        private final class Range {
            boolean losesEncoding;
            final long start;
            final int first=pages.size()+1;
            final StructuredField inherited=medium;
            final DigestOutputStream hash=new DigestOutputStream(OutputStream.nullOutputStream(),AfpGroups.sha256());
            Range(long start) { this.start=start; }
            Part finish(long end,int last) throws IOException {
                if (first>last) throw new IOException("Empty group at byte "+start);
                return new Part(document,inherited,start,end,first,last,hash.getMessageDigest().digest(),losesEncoding);
            }
        }

        // A tag's own CGCSGID protects only CHAR data that follows it. Delay
        // rejection until a part is selected so unaffected recipients stay usable.
        private void checkTag(StructuredField field) throws IOException {
            boolean fileLost=encodings.changes(false);
            boolean groupLost=page!=null && encodings.changes(true);
            if (!fileLost && !groupLost) return;
            byte[] data=field.payload();
            boolean more=(field.flags()&32)!=0;
            if (more || tagFragments!=null) {
                if (tagFragments==null) tagFragments=new ByteArrayOutputStream();
                if (data.length>65_527-tagFragments.size()) throw new IOException("TLE inspection limit");
                tagFragments.writeBytes(data);
                if (more) return;
                data=tagFragments.toByteArray();
                tagFragments=null;
            }
            for (int p=0;p<data.length;) {
                int n=data[p]&255;
                if (n<2 || n>data.length-p) throw new IOException("Invalid TLE triplet");
                if (data[p+1]==1) return;
                if (data[p+1]==2 || data[p+1]==0x36) {
                    if (fileLost) {
                        body.losesEncoding=true;
                        if (group!=null) group.losesEncoding=true;
                    }
                    if (groupLost) page.losesEncoding=true;
                    return;
                }
                p+=n;
            }
        }

        @Override public void field(AfpScanner.Entry entry) throws IOException {
            var scope=entry.scope();
            var f=entry.field();
            int id=f.identifier();
            long end=entry.offset()+f.encodedLength();
            if (scope.domains().contains(0xd3a8c6)) {
                if (id==0xd3a8a8) throw new IOException("Document resources cannot be sliced");
                if (id==0xd3a8c6) resourcesStart=entry.offset();
                resourcesEnd=end;
                return;
            }
            if (scope.index()!=0 || id==0xd3afaf || id==0xd3abaf || id==0xd3b490)
                throw new IOException("Index or page reference at byte "+entry.offset());
            if ((f.flags() & 32)!=0 && (id>>>8==0xd3a8 || id>>>8==0xd3a9 || id==0xd3abcc))
                throw new IOException("Segmented boundary at byte "+entry.offset());
            encodings.field(f);
            if (id==0xd3a090) checkTag(f);
            switch(id) {
                case 0xd3a8a8 -> { document=new Document(header(f)); medium=null; body=new Range(end); }
                case 0xd3a9a8 -> {
                    document.end=header(f);
                    documents.add(body.finish(entry.offset(),pages.size()));
                    body=null;
                }
                case 0xd3a8ad -> { if (scope.groups().size()==1) group=new Range(entry.offset()); }
                case 0xd3a8af -> {
                    if (pages.size()>=100_000) throw new IOException("Reprint page limit");
                    page=new Range(entry.offset());
                }
                case 0xd3abcc -> medium=header(f);
                case 0xd3a8cc,0xd3a8d9 -> throw new IOException("Inherited document controls at byte "+entry.offset());
                case 0xd3a8a5,0xd3a9a5,0xd3eeee -> { }
                default -> {
                    if (page==null && group==null)
                        throw new IOException("Unsupported document control at byte "+entry.offset());
                }
            }
            if (body!=null && id!=0xd3a8a8) f.write(body.hash);
            if (group!=null) f.write(group.hash);
            if (page!=null) f.write(page.hash);
            if (id==0xd3a9af) {
                pages.add(page.finish(end,pages.size()+1));
                page=null;
            } else if (id==0xd3a9ad && scope.groups().size()==1) {
                groups.put(scope.groups().getFirst(),group.finish(end,pages.size()));
                group=null;
            }
        }

        private StructuredField header(StructuredField f) throws IOException {
            if ((headerBudget-=f.encodedLength())<0) throw new IOException("Reprint header limit");
            return f;
        }
    }
}
