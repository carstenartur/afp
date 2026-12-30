// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.desktop.PageComparison;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Positional comparison of stable, local files. Reports never include field contents or text. */
public final class AfpComparison {
    private AfpComparison() {}

    public enum Kind { STREAM, STRUCTURE, METADATA, BARCODE, TEXT, RESOURCE, OTHER }
    public record ChangedPage(int number, PageComparison.Difference difference) {}
    /** Missing trailing pages follow min(leftPages,rightPages). Up to 200 changed pairs are retained. */
    public record Report(int leftPages, int rightPages, int changedPairs,
                         List<ChangedPage> pages, Set<Kind> changedFields) {
        public Report {
            pages = List.copyOf(pages);
            changedFields = Set.copyOf(changedFields);
        }
        public boolean identical() {
            return leftPages == rightPages && changedPairs == 0 && changedFields.isEmpty();
        }
    }

    public static Report compare(Path left, Path right, AfpPageReader reader,
                                 PageComparison.Options options) throws IOException {
        var before = fingerprints(left);
        var after = fingerprints(right);
        var changed = EnumSet.noneOf(Kind.class);
        for (var k : Kind.values()) if (!Arrays.equals(before.get(k),after.get(k))) changed.add(k);
        // A one-element handoff keeps the two push readers in step without buffering the job.
        var queue = new ArrayBlockingQueue<Delivery>(1);
        var stopped = new AtomicBoolean();
        class Collector {
            int l, r, count;
            boolean end;
            final List<ChangedPage> pages = new ArrayList<>();
            DocumentPage next() throws IOException {
                if (end) return null;
                try {
                    var item = queue.take();
                    if (item.failure instanceof IOException e) throw e;
                    if (item.failure instanceof RuntimeException e) throw e;
                    if (item.failure instanceof Error e) throw e;
                    if (item.model == null) { end = true; return null; }
                    r++;
                    return new DocumentPage(item.model);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Comparison interrupted");
                }
            }
            void accept(PageModel model) throws IOException {
                l++;
                var candidate = next();
                if (candidate == null) return;
                var diff = PageComparison.compare(new DocumentPage(model),candidate,options);
                if (!diff.identical()) {
                    count++;
                    if (pages.size() < 200) pages.add(new ChangedPage(l,diff));
                }
            }
        }
        var result = new Collector();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var input = new BufferedInputStream(Files.newInputStream(left))) {
            var task = pool.submit(() -> produce(right,reader,queue,stopped));
            try {
                reader.read(input,result::accept);
                while (result.next() != null) { /* count remaining pages */ }
            } finally {
                stopped.set(true);
                task.cancel(true);
            }
        }
        return new Report(result.l,result.r,result.count,result.pages,changed);
    }

    private record Delivery(PageModel model, Throwable failure) {}

    private static void produce(Path path, AfpPageReader reader, BlockingQueue<Delivery> queue,
                                AtomicBoolean stopped) {
        Throwable failure = null;
        try (var in = new BufferedInputStream(Files.newInputStream(path))) {
            reader.read(in,page -> {
                try {
                    if (stopped.get()) throw new InterruptedIOException("Comparison cancelled");
                    queue.put(new Delivery(page,null));
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Comparison cancelled");
                }
            });
        } catch (IOException | RuntimeException | Error e) { failure = e; }
        try { if (!stopped.get()) queue.put(new Delivery(null,failure)); }
        catch (InterruptedException cancelled) { Thread.currentThread().interrupt(); }
    }

    private static Map<Kind,byte[]> fingerprints(Path file) throws IOException {
        var streams = new EnumMap<Kind,DigestOutputStream>(Kind.class);
        try {
            for (Kind kind : Kind.values()) streams.put(kind,
                    new DigestOutputStream(OutputStream.nullOutputStream(),MessageDigest.getInstance("SHA-256")));
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
        try (var input = new BufferedInputStream(Files.newInputStream(file))) {
            for (StructuredField f; (f=StructuredField.read(input)) != null;) {
                f.write(streams.get(Kind.STREAM));
                f.write(streams.get(kind(f.identifier())));
            }
        }
        var result = new EnumMap<Kind,byte[]>(Kind.class);
        streams.forEach((key,value) -> result.put(key,value.getMessageDigest().digest()));
        return result;
    }

    private static Kind kind(int id) {
        return switch (id & 255) {
            case 0xa8,0xad,0xaf -> Kind.STRUCTURE;
            case 0x90,0xa7,0xee -> Kind.METADATA;
            case 0xeb -> Kind.BARCODE;
            case 0x9b -> Kind.TEXT;
            case 0x87,0x89,0x8a,0xc3,0xc6,0xc7,0xcd,0xce,0x5f,0xbb,0xfb,0xdf -> Kind.RESOURCE;
            default -> Kind.OTHER;
        };
    }
}
