// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.ppml.PpmlInput.Node;
import java.io.*;
import java.util.*;

/** One isolated PPML dataset. Each DOCUMENT has its own one-based ordinal. */
public final class PpmlJob {
    public record PageInfo(int document, String documentLabel, String label,
                           double width, double height, int sources) {}
    record Sheet(Node page, double[] trim, PageInfo info) {}
    record Occurrence(Node content, Node occurrence) {}
    final Map<Node,Occurrence> references = new IdentityHashMap<>();
    final Map<Node,byte[]> assets = new IdentityHashMap<>();
    final List<Sheet> sheets = new ArrayList<>();
    int documents;
    public int documentCount() { return documents; }
    private PpmlJob() {}

    /** Caller owns input. Only explicitly passed files and ZIP entries can satisfy references. */
    public static PpmlJob read(InputStream input, Map<String,byte[]> attachments) throws IOException {
        var data = PpmlInput.read(input,attachments);
        PpmlProfile.check(data.root());
        var job = new PpmlJob();
        new PpmlResources(job,data.files()).resolve(data.root());
        return job;
    }

    public static PpmlJob read(InputStream input) throws IOException { return read(input,Map.of()); }

    public io.github.carstenartur.document.DocumentJob.Source source(PpmlRenderer renderer) {
        return source(renderer,PpmlDecoders.standard());
    }

    /** Each emission owns its resource budget and decoded images. */
    public io.github.carstenartur.document.DocumentJob.Source source(PpmlRenderer renderer,PpmlDecoders decoders) {
        Objects.requireNonNull(renderer);
        Objects.requireNonNull(decoders);
        return sink -> renderer.emit(this,sink,decoders);
    }

    public io.github.carstenartur.document.DocumentJob.Source source() {
        return source(new PpmlRenderer(144,null));
    }

    public List<PageInfo> pages() { return sheets.stream().map(Sheet::info).toList(); }
    public int uniqueSources() { return assets.size(); }
    public int references() { return references.size(); }
}
