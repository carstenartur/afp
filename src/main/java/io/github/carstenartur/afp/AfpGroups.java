// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** One recipient per outermost named page group. No inferred boundaries or filename templates. */
public final class AfpGroups {
    private AfpGroups() {}

    public record Group(int document, int group, int firstPage, int lastPage, Map<String,String> attributes) {
        public Group {
            if (document <= 0 || group <= 0 || firstPage <= 0 || lastPage < firstPage)
                throw new IllegalArgumentException("Invalid group range");
            attributes = Map.copyOf(attributes);
        }
        @Override public String toString() { return "Group "+group+" pages "+firstPage+"-"+lastPage; }
    }

    /** NOP decoders are stateful. Supply fresh instances for each job. */
    public record Selection(Charset fallback, Set<String> keys, List<NopDecoder> profiles) {
        public static final Selection NONE = new Selection(Charset.forName("IBM500"),Set.of(),List.of());
        public Selection {
            Objects.requireNonNull(fallback);
            keys = Set.copyOf(keys);
            profiles = List.copyOf(profiles);
            if (keys.size()>128 || profiles.size()>16) throw new IllegalArgumentException("Selection too large");
            for (String key : keys) {
                if (key.length() <= 4 || key.length() > 256 || !(key.startsWith("TLE:") || key.startsWith("NOP:")))
                    throw new IllegalArgumentException("Expected TLE:name or NOP:name");
                if (key.startsWith("NOP:") && profiles.isEmpty())
                    throw new IllegalArgumentException("Supply an explicit NOP profile");
            }
        }
    }

    public static List<Group> scan(Path path) throws IOException {
        return index(path,Selection.NONE).groups();
    }

    public static List<Group> scan(Path path, Charset fallback, Set<String> keys,
                                   List<NopDecoder> profiles) throws IOException {
        return index(path,new Selection(fallback,keys,profiles)).groups();
    }

    static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    static DigestInputStream open(Path path) throws IOException {
        return new DigestInputStream(new BufferedInputStream(Files.newInputStream(path)),sha256());
    }

    record Index(List<Group> groups, byte[] digest) {
        void verify(DigestInputStream input) throws IOException {
            if (input.read() != -1 || !Arrays.equals(digest,input.getMessageDigest().digest()))
                throw new IOException("Input changed between job passes");
        }
    }

    static Index index(Path path, Selection selection) throws IOException {
        var ranges = new Ranges();
        byte[] digest;
        try (var in = open(path)) {
            AfpScanner.scan(in,AfpScanner.Mode.COMPATIBLE,ranges::field,ranges::diagnostic);
            digest = in.getMessageDigest().digest();
        }
        ranges.check();
        if (ranges.groups.isEmpty()) throw new IOException("No complete outer page groups");
        var index = new Index(List.copyOf(ranges.groups),digest);
        if (selection.keys().isEmpty()) return index;
        var values = new HashMap<Integer,Map<String,String>>();
        try (var in = open(path)) {
            AfpMetadata.read(in,AfpScanner.Mode.COMPATIBLE,selection.fallback(),selection.profiles(),item -> {
                var scope = item.entry().scope();
                if (scope.groups().size()!=1 || scope.page()!=0 || scope.index()!=0 || item.name()==null
                        || scope.domains().getLast()!=0xd3a8ad
                        || item.tag()!=null && item.tag().reference()!=null) return;
                String key = item.source()+":"+item.name();
                if (!selection.keys().contains(key)) return;
                String value = item.value();
                if (value==null || value.length()>65536 || (ranges.remaining -= key.length()+value.length()+64) < 0)
                    throw new IOException("Group metadata missing or too large");
                var attributes = values.computeIfAbsent(scope.groups().getFirst(),k -> new HashMap<>());
                if (attributes.putIfAbsent(key,value)!=null)
                    throw new IOException("Duplicate selected group attribute at byte "+item.entry().offset());
            },ranges::diagnostic);
            ranges.check();
            index.verify(in);
        }
        return new Index(index.groups.stream().map(g -> new Group(g.document,g.group,g.firstPage,g.lastPage,
                values.getOrDefault(g.group,Map.of()))).toList(),digest);
    }

    private static final class Ranges {
        final List<Group> groups = new ArrayList<>();
        long bad = -1;
        int pages, first, remaining = 8_000_000;
        void diagnostic(AfpScanner.Diagnostic issue) { if (bad < 0) bad = issue.offset(); }
        void check() throws IOException {
            if (bad>=0) throw new IOException("Ambiguous structure or metadata at byte "+bad);
        }
        void field(AfpScanner.Entry entry) throws IOException {
            check();
            var scope = entry.scope();
            switch (entry.field().identifier()) {
                case 0xd3a8ad -> {
                    if (scope.page()!=0 || scope.document()==0)
                        throw new IOException("Invalid group location at byte "+entry.offset());
                    if (scope.groups().size()==1) first = pages+1;
                }
                case 0xd3a8af -> {
                    if (scope.groups().isEmpty() || ++pages>100_000)
                        throw new IOException("Ungrouped page or page limit at byte "+entry.offset());
                }
                case 0xd3a9ad -> {
                    if (scope.groups().size()!=1) return;
                    if (pages<first) throw new IOException("Empty recipient group at byte "+entry.offset());
                    groups.add(new Group(scope.document(),scope.groups().getFirst(),first,pages,Map.of()));
                }
                default -> { }
            }
        }
    }
}
