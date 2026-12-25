package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;

/** Strict initial semantic subset with optional externally configured text metrics. */
public final class AfpPageReader implements DocumentReader {
    private final io.github.carstenartur.afp.model.FontResource font;
    private final java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts;
    private final java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts;
    private final io.github.carstenartur.afp.model.DocumentLimits limits;
    public AfpPageReader() { this(io.github.carstenartur.afp.model.DocumentLimits.DEFAULT); }
    public AfpPageReader(io.github.carstenartur.afp.model.DocumentLimits limits) {
        this.font = null; this.localFonts = java.util.Map.of(); this.namedFonts = java.util.Map.of();
        this.limits=java.util.Objects.requireNonNull(limits);
    }
    public AfpPageReader(io.github.carstenartur.afp.model.FontResource font) {
        this(font,java.util.Map.of());
    }
    public AfpPageReader(io.github.carstenartur.afp.model.FontResource font,
                         java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts) {
        this(font,localFonts,java.util.Map.of());
    }
    public AfpPageReader(io.github.carstenartur.afp.model.FontResource font,
                         java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts,
                         java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts) {
        this(font,localFonts,namedFonts,io.github.carstenartur.afp.model.DocumentLimits.DEFAULT);
    }
    public AfpPageReader(io.github.carstenartur.afp.model.FontResource font,
                         java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts,
                         java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts,
                         io.github.carstenartur.afp.model.DocumentLimits limits) {
        this.limits=java.util.Objects.requireNonNull(limits);
        this.font = java.util.Objects.requireNonNull(font);
        this.namedFonts = java.util.Map.copyOf(namedFonts);
        this.localFonts = java.util.Map.copyOf(localFonts);
        for (int id : this.localFonts.keySet()) {
            if (id < 1 || id > 254) throw new IllegalArgumentException("Invalid local font ID");
        }
    }
    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        try {
            new AfpParser().parse(input, new AfpListener() {
                private final io.github.carstenartur.afp.model.DocumentBudget budget = limits.newBudget();
                private final PageEnvironment page = new PageEnvironment();
                private PtocaTextInterpreter text;
                private final java.util.ArrayList<PageModel.Mark> marks = new java.util.ArrayList<>();
                private PageFontResources pageFonts;
                private boolean inText;
                private ImageObjectReader image;
                @Override public void beginPage() {
                    page.beginPage(); image = null; pageFonts = new PageFontResources(localFonts,namedFonts); marks.clear(); text = null; inText = false;
                }
                @Override public void field(StructuredField field) {
                    if (field.flags() != 0) fail("Unsupported structured field flags");
                    switch (field.identifier()) {
                        case 0xd3a8a8, 0xd3a9a8, 0xd3a8ad, 0xd3a9ad, 0xd3a8af, 0xd3a9af, 0xd3eeee -> { }
                        case 0xd3a8c9 -> {
                            page.beginEnvironment();
                        }
                        case 0xd3a9c9 -> {
                            page.endEnvironment();
                        }
                        case 0xd3a6af -> {
                            try { page.descriptor(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3ab8a -> {
                            if (!page.inEnvironment()) fail("Font mapping outside environment group");
                            try {
                                pageFonts.map(field.body());
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a8fb -> {
                            if (!page.ready() || inText || image != null)
                                fail("Unexpected image object");
                            image = new ImageObjectReader(budget);
                        }
                        case 0xd3a8c7, 0xd3a6c3, 0xd3acc3, 0xd3a9c7, 0xd3eefb, 0xd3a9fb -> {
                            if (image == null) fail("Field outside image object");
                            try {
                                if (field.identifier() == 0xd3a9fb) {
                                    marks.add(image.finish());
                                    image = null;
                                } else {
                                    image.field(field);
                                }
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a89b -> {
                            if (font == null || !page.ready() || inText || image != null) fail("Unsupported presentation text object");
                            text = new PtocaTextInterpreter(font,page.geometry().inlineScale(),page.geometry().baselineScale());
                            text.localFonts(pageFonts.snapshot());
                            inText = true;
                        }
                        case 0xd3ee9b -> {
                            if (!inText) fail("Unexpected presentation text data");
                            try { PtocaReader.read(field.body(),text); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a99b -> {
                            if (!inText) fail("Unexpected end presentation text");
                            marks.addAll(text.resolvedMarks());
                            text = null;
                            inText = false;
                        }
                        default -> fail("Unsupported field: " + Integer.toHexString(field.identifier()));
                    }
                }
                @Override public void endPage() {
                    if (!page.ready() || inText || image != null) fail("Missing page geometry or unclosed environment");
                    try { receiver.render(new PageModel(page.geometry().width(),page.geometry().height(),marks)); } catch (IOException e) { throw new UncheckedIOException(e); }
                    page.endPage();
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
    }
    private static void fail(String message) { throw new UncheckedIOException(new IOException(message)); }
}
