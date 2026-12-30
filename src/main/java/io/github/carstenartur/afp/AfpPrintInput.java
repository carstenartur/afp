// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.analysis.PrintInput;
import io.github.carstenartur.document.structure.Structure;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.Objects;

/** AFP input for display-based print analysis and job comparison. */
public final class AfpPrintInput implements PrintInput {
    private static final FontResource FALLBACK =
            new FontResource("Monospaced", Charset.forName("IBM500"), 10, Map.of());
    private final AfpPageReader reader;
    private final boolean reportFallback;

    /** Use a 10 pt monospaced IBM500 fallback for text without a selected font. */
    public AfpPrintInput() {
        reader = new AfpPageReader(FALLBACK);
        reportFallback = true;
    }

    /** Supply a strict reader or one configured with the job's font mappings and color profile. */
    public AfpPrintInput(AfpPageReader reader) {
        this.reader = Objects.requireNonNull(reader);
        reportFallback = false;
    }

    @Override public String format() { return "afp"; }

    /** Each AFP page descriptor supplies its own size, overriding the caller's media defaults. */
    @Override public DocumentJob.Source source(InputStream input, double width, double height) {
        var source = reader.source(input);
        if (!reportFallback) return source;
        return sink -> source.emit(page -> sink.accept(page instanceof DocumentPage afp && usesFallback(afp)
                ? new FallbackPage(page) : page));
    }

    // The default reader has no other logical mapping. Native glyphs become paths or images.
    private static boolean usesFallback(DocumentPage page) {
        for (var mark : page.model().marks()) {
            while (mark instanceof PageModel.Positioned positioned) mark = positioned.mark();
            if (mark instanceof PageModel.Text text && !text.value().isEmpty()
                    && text.fontFamily().equals(FALLBACK.family())) return true;
        }
        return false;
    }

    private record FallbackPage(Page delegate) implements Page {
        @Override public double width() { return delegate.width(); }
        @Override public double height() { return delegate.height(); }
        @Override public Structure structure() { return delegate.structure(); }
        @Override public void replay(Canvas canvas) throws IOException {
            if (canvas.inventory())
                canvas.resource("substitution", "AFP text uses the Monospaced 10 pt, IBM500 fallback");
            delegate.replay(canvas);
        }
    }
}
