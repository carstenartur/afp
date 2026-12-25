package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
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
                private PageModel page;
                private PtocaTextInterpreter text;
                private final java.util.ArrayList<PageModel.Mark> marks = new java.util.ArrayList<>();
                private final java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> pageFonts = new java.util.HashMap<>();
                private boolean inText;
                private IocaImageReader image;
                private ObjectAreaDescriptor areaDescriptor;
                private ObjectAreaPosition areaPosition;
                private boolean inObjectEnvironment, objectEnvironmentSeen, imageDataSeen;
                private double inlineScale, baselineScale;
                private boolean inPage;
                private boolean inEnvironment;
                private boolean environmentSeen;
                @Override public void beginPage() {
                    page = null; image = null; pageFonts.clear(); pageFonts.putAll(localFonts); marks.clear(); text = null; inText = false; inPage = true; inEnvironment = false; environmentSeen = false;
                }
                @Override public void field(StructuredField field) {
                    if (field.flags() != 0) fail("Unsupported structured field flags");
                    switch (field.identifier()) {
                        case 0xd3a8a8, 0xd3a9a8, 0xd3a8ad, 0xd3a9ad, 0xd3a8af, 0xd3a9af, 0xd3eeee -> { }
                        case 0xd3a8c9 -> {
                            if (!inPage || environmentSeen) fail("Unexpected environment group");
                            inEnvironment = true; environmentSeen = true;
                        }
                        case 0xd3a9c9 -> {
                            if (!inEnvironment || page == null) fail("Incomplete environment group");
                            inEnvironment = false;
                        }
                        case 0xd3a6af -> {
                            if (!inEnvironment || page != null) fail("Unexpected page descriptor");
                            byte[] b = field.body();
                            if (b.length != 15 || b[0] != 0 || b[1] != 0) fail("Unsupported page descriptor");
                            int xu = number(b,2,2), yu = number(b,4,2);
                            int x = number(b,6,3), y = number(b,9,3);
                            if (xu == 0 || yu == 0 || x == 0 || y == 0 || x > 0x7fffff || y > 0x7fffff) fail("Invalid page geometry");
                            inlineScale = 720.0/xu; baselineScale = 720.0/yu;
                            page = new PageModel(inlineScale*x,baselineScale*y,List.of());
                        }
                        case 0xd3ab8a -> {
                            if (!inEnvironment) fail("Font mapping outside environment group");
                            try {
                                var mappings = CodedFontMapping.read(field.body(),java.nio.charset.Charset.forName("IBM037"));
                                for (var entry : mappings.entrySet()) {
                                    var resource = namedFonts.get(entry.getValue());
                                    if (resource == null) fail("Unresolved coded font: " + entry.getValue());
                                    if (pageFonts.putIfAbsent(entry.getKey(),resource)!=null)
                                        fail("Duplicate local font mapping: " + entry.getKey());
                                }
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a8fb -> {
                            if (!inPage || page == null || inEnvironment || inText || image != null)
                                fail("Unexpected image object");
                            image = new IocaImageReader(16_000_000,true);
                            image.documentBudget(budget);
                            areaDescriptor = null; areaPosition = null;
                            inObjectEnvironment = false; objectEnvironmentSeen = false; imageDataSeen = false;
                        }
                        case 0xd3a8c7 -> {
                            if (image == null || objectEnvironmentSeen || imageDataSeen) fail("Unexpected object environment");
                            inObjectEnvironment = true; objectEnvironmentSeen = true;
                        }
                        case 0xd3a6c3 -> {
                            if (!inObjectEnvironment || areaDescriptor != null) fail("Unexpected object area descriptor");
                            try { areaDescriptor = ObjectAreaDescriptor.read(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3acc3 -> {
                            if (!inObjectEnvironment || areaPosition != null) fail("Unexpected object area position");
                            try { areaPosition = ObjectAreaPosition.read(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a9c7 -> {
                            if (!inObjectEnvironment || areaDescriptor == null || areaPosition == null)
                                fail("Incomplete object environment");
                            inObjectEnvironment = false;
                        }
                        case 0xd3eefb -> {
                            if (image == null || inObjectEnvironment) fail("Image data outside image content");
                            imageDataSeen = true;
                            try { IocaParameterReader.read(field.body(),image); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a9fb -> {
                            if (image == null || inObjectEnvironment) fail("Unexpected end image object");
                            try { marks.add(areaDescriptor == null ? image.finish(0,0) : image.finish(areaDescriptor.resolve(areaPosition))); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                            image = null;
                        }
                        case 0xd3a89b -> {
                            if (font == null || page == null || inEnvironment || inText || image != null || !inPage) fail("Unsupported presentation text object");
                            text = new PtocaTextInterpreter(font,inlineScale,baselineScale);
                            text.localFonts(pageFonts);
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
                    if (page == null || inEnvironment || inText || image != null) fail("Missing page geometry or unclosed environment");
                    try { receiver.render(new PageModel(page.width(),page.height(),marks)); } catch (IOException e) { throw new UncheckedIOException(e); }
                    inPage = false;
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
    }
    private static int number(byte[] bytes,int offset,int length) {
        int value = 0;
        for (int i=0;i<length;i++) value = (value << 8) | Byte.toUnsignedInt(bytes[offset+i]);
        return value;
    }
    private static void fail(String message) { throw new UncheckedIOException(new IOException(message)); }
}
