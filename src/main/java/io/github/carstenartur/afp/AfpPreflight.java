// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.PageRenderer;
import io.github.carstenartur.document.DocumentJob;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/** Producer diagnostics plus a separate rehearsal of the configured output, including finish(). */
public final class AfpPreflight {
    private AfpPreflight() {}

    /** Use only a local encoder writing exclusively to the supplied discard stream. */
    @FunctionalInterface public interface Encoder {
        DocumentJob.Target open(OutputStream discard) throws IOException;
    }

    /** A zero field or page means no corresponding source location. Offset is zero based. */
    public record Blocker(String code, int document, int page, int field, long offset, String hint) {}

    public record Report(AfpValidator.Report structure, int pages, Blocker blocker) {
        public boolean outputComplete() { return blocker == null; }
        public boolean ready() { return structure.valid() && outputComplete(); }
        public String json() {
            StringBuilder b = new StringBuilder("{\"version\":1,\"ready\":").append(ready())
                    .append(",\"pages\":").append(pages).append(",\"structure\":").append(structure.json())
                    .append(",\"blocker\":");
            if (blocker == null) return b.append("null}").toString();
            b.append("{\"code\":");
            AfpMetadataExport.quote(b,blocker.code());
            b.append(",\"document\":").append(blocker.document()).append(",\"page\":").append(blocker.page())
                    .append(",\"field\":").append(blocker.field()).append(",\"offset\":").append(blocker.offset())
                    .append(",\"hint\":");
            AfpMetadataExport.quote(b,blocker.hint());
            return b.append("}}").toString();
        }
    }

    public static Report check(Path file, AfpPageReader reader, AfpResourceLibrary resources,
                               Encoder encoder, DocumentJob.Limits limits) throws IOException {
        Objects.requireNonNull(encoder);
        AfpValidator.Report structure;
        try (var in = new BufferedInputStream(Files.newInputStream(file))) {
            structure = AfpValidator.validate(in);
        }
        var state = new Progress();
        try (var in = new BufferedInputStream(Files.newInputStream(file))) {
            try {
                var target = encoder.open(OutputStream.nullOutputStream());
                DocumentJob.run(sink -> {
                    state.phase = "INPUT";
                    reader.readTracked(in,PageRenderer.to(page -> {
                        state.phase = "OUTPUT";
                        sink.accept(page);
                        state.pages++;
                        state.phase = "INPUT";
                    }),resources,0,state::field);
                    state.phase = "FINISH";
                    state.field = state.page = state.document = 0;
                    state.offset = state.next;
                },target,limits);
                if (state.pages == 0)
                    return new Report(structure,0,state.issue("EMPTY","Supply a document with at least one page."));
                return new Report(structure,state.pages,null);
            } catch (IOException | UnsupportedOperationException | IllegalArgumentException | IllegalStateException e) {
                return new Report(structure,state.pages,state.problem(e));
            }
        }
    }

    private static final class Progress {
        String phase = "SETUP";
        int pages, document, page, field;
        long offset, next;

        boolean field(StructuredField f) {
            if (field == 0xd3a9af) page = 0;
            field = f.identifier();
            if (field == 0xd3a8a8) document++;
            if (field == 0xd3a8af) page = pages+1;
            offset = next;
            next += f.encodedLength();
            return true;
        }

        Blocker issue(String code, String hint) {
            return new Blocker(code,document,page,field,offset,hint);
        }

        Blocker problem(Exception e) {
            // Never copy the exception message into a report. It may contain customer data.
            String detail = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            if (e instanceof UnresolvedFontException || detail.contains("font") || detail.contains("glyph")
                    || detail.endsWith("requires text"))
                return issue(phase+"_FONT", phase.equals("INPUT")
                        ? "Resolve the coded font, character set and code page for the local font ID."
                        : "Supply an embeddable output font covering the text or resolve glyph outlines.");
            if (e instanceof java.nio.charset.CharacterCodingException)
                return issue("ENCODING","Verify the coded font and the text code page.");
            if (detail.contains("limit") || detail.contains("budget"))
                return issue(phase+"_LIMIT","Check page geometry and resource budgets before splitting the job.");
            if (detail.contains("barcode") || detail.contains("bcoca") || (field & 255) == 0xeb)
                return issue("BARCODE","Check the BDD type, modifier, dimensions and BDA parameters.");
            if (detail.contains("overlay") || detail.contains("resource") || detail.contains("medium map")
                    || detail.contains("segment"))
                return issue("RESOURCE","Check inline definitions and the explicitly supplied resource library.");
            return issue(phase,switch (phase) {
                case "INPUT" -> "Inspect the last observed field and producer diagnostics for unsupported input.";
                case "FINISH" -> "Check the output page count, final resources and target constraints.";
                case "SETUP" -> "Check output settings, fonts and profiles.";
                default -> "Check the target capabilities and page size at this page end.";
            });
        }
    }
}
