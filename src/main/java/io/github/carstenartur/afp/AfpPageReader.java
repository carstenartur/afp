package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;

/** Strict initial semantic subset with optional externally configured text metrics. */
public final class AfpPageReader implements DocumentReader {
    private final FontLibrary library;
    private final OpenTypeLanguage language;
    private final io.github.carstenartur.afp.model.FontResource font;
    private final java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts;
    private final java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts;
    private final io.github.carstenartur.afp.model.DocumentLimits limits;
    private final java.util.Map<String,FocaRasterFont> rasterFonts;
    public AfpPageReader() { this(io.github.carstenartur.afp.model.DocumentLimits.DEFAULT); }
    public AfpPageReader(io.github.carstenartur.afp.model.DocumentLimits limits) {
        this.library=FontLibrary.EMPTY;
        this.language=OpenTypeLanguage.DEFAULT;
        this.rasterFonts=java.util.Map.of();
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
        this.library=FontLibrary.EMPTY;
        this.language=OpenTypeLanguage.DEFAULT;
        this.rasterFonts=java.util.Map.of();
        this.font = font;
        this.namedFonts = java.util.Map.copyOf(namedFonts);
        this.localFonts = java.util.Map.copyOf(localFonts);
        for (int id : this.localFonts.keySet()) {
            if (id < 1 || id > 254) throw new IllegalArgumentException("Invalid local font ID");
        }
    }
    /** Strict reader with explicit resource mappings and no initial font. */
    public static AfpPageReader withFontResources(
            java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts,
            java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts,
            io.github.carstenartur.afp.model.DocumentLimits limits) {
        return new AfpPageReader(null, localFonts, namedFonts, limits);
    }

    /** Keys are character-set/code-page pairs or explicitly resolved coded-font aliases. */
    public static AfpPageReader withRasterFonts(java.util.Map<String,FocaRasterFont> fonts,
                                                io.github.carstenartur.afp.model.DocumentLimits limits) {
        return new AfpPageReader(fonts,limits);
    }
    private AfpPageReader(java.util.Map<String,FocaRasterFont> fonts,
                          io.github.carstenartur.afp.model.DocumentLimits limits) {
        this.library=FontLibrary.EMPTY;
        this.language=OpenTypeLanguage.DEFAULT;
        this.rasterFonts=java.util.Map.copyOf(fonts);
        this.limits=java.util.Objects.requireNonNull(limits);
        this.font=null;
        this.localFonts=java.util.Map.of();
        this.namedFonts=java.util.Map.of();
    }

    /** Return a reader with the same mappings and limits plus an explicit fallback library. */
    public AfpPageReader withFontLibrary(FontLibrary external) { return new AfpPageReader(this,external,language); }

    /** Use OpenType script and language tags, for example "hani" and "JAN". */
    public AfpPageReader withOpenTypeLanguage(String script,String langSys) {
        return new AfpPageReader(this,library,new OpenTypeLanguage(
                OpenTypeLanguage.tag(script),OpenTypeLanguage.tag(langSys),language.harfBuzz(),language.features(),
                language.variations(),language.palette()));
    }

    /**
     * Shape UCT with the system HarfBuzz library through optional JNA.
     * Missing native support fails at the first shaped run. TRN and explicit GLC IDs are unchanged.
     */
    public AfpPageReader withHarfBuzz() {
        return withHarfBuzz(java.util.Map.of());
    }

    /** Set global UCT feature values by four-character OpenType tag. Zero disables a feature. */
    public AfpPageReader withHarfBuzz(java.util.Map<String,Integer> features) {
        return new AfpPageReader(this,library,new OpenTypeLanguage(language.script(),language.language(),true,features,
                language.variations(),language.palette()));
    }

    /** Enable HarfBuzz and set OpenType design coordinates, for example Map.of("wght", 650.0). */
    public AfpPageReader withFontVariations(java.util.Map<String,Double> axes) {
        return new AfpPageReader(this,library,new OpenTypeLanguage(language.script(),language.language(),true,
                language.features(),axes,language.palette()));
    }

    /** Enable HarfBuzz and select a zero-based CPAL palette for COLR layers. */
    public AfpPageReader withColorPalette(int index) {
        if (index<0) throw new IllegalArgumentException("Negative palette");
        return new AfpPageReader(this,library,new OpenTypeLanguage(language.script(),language.language(),true,
                language.features(),language.variations(),index));
    }

    private AfpPageReader(AfpPageReader source,FontLibrary external,OpenTypeLanguage language) {
        this.language=language;
        library=java.util.Objects.requireNonNull(external);
        font=source.font;
        localFonts=source.localFonts;
        namedFonts=source.namedFonts;
        limits=source.limits;
        rasterFonts=source.rasterFonts;
    }

    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        try {
            new AfpParser().parse(input, new AfpListener() {
                private final io.github.carstenartur.afp.model.DocumentBudget budget = limits.newBudget();
                private final ExternalImageResources resources = new ExternalImageResources(budget,library,language);
                private final FormResources forms=new FormResources(budget);
                private FormResources.Page overlays;
                private final MatrixBarcode barcode=new MatrixBarcode();
                private PageEnvironment page = new PageEnvironment();
                private TextObjectReader text;
                private final java.util.ArrayList<PageModel.Mark> marks = new java.util.ArrayList<>();
                private PageFontResources pageFonts;
                private ImageObjectReader image;
                @Override public void beginPage() {
                    overlays=forms.new Page();
                    page.beginPage(); image = null; pageFonts = new PageFontResources(localFonts,namedFonts,rasterFonts,budget); pageFonts.inline(resources.fonts); marks.clear(); text = null;
                }
                @Override public void field(StructuredField field) {
                    if (field.flags() != 0) fail("Unsupported structured field flags");
                    try {
                        field=forms.route(field);
                        if (field==null) return;
                        if (!resources.active() && barcode.accept(field,marks,budget)) return;
                        if (field.identifier()==0xd3abd8) {
                            overlays.map(field.body());
                            return;
                        }
                        if (field.identifier()==0xd3afd8) {
                            if (!page.ready()) throw new IOException("Missing page environment");
                            var outer=page;
                            var fonts=pageFonts;
                            page=new PageEnvironment();
                            page.beginPage();
                            pageFonts=new PageFontResources(localFonts,namedFonts,rasterFonts,budget);
                            pageFonts.inline(resources.fonts);
                            for (var item:overlays.include(field.body())) field(item);
                            page.endPage();
                            page=outer;
                            pageFonts=fonts;
                            return;
                        }
                    } catch (IOException e) { throw new UncheckedIOException(e); }
                    if (resources.active() || field.identifier()==0xd3a8c6) {
                        try { resources.field(field); }
                        catch (IOException e) { throw new UncheckedIOException(e); }
                        return;
                    }
                    switch (field.identifier()) {
                        case 0xd3a8a8, 0xd3a9a8, 0xd3a8ad, 0xd3a9ad, 0xd3a8af, 0xd3a9af, 0xd3eeee -> { }
                        case 0xd3a8c9 -> {
                            page.beginEnvironment();
                        }
                        case 0xd3a9c9 -> {
                            page.endEnvironment();
                        }
                        case 0xd3a6af -> {
                            try { page.descriptor(field); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3b19b -> {
                            try { page.textDescriptor(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3abc3 -> {
                            if (!page.inEnvironment()) fail("MDR outside environment group");
                            try { pageFonts.mapObjects(field.body(),resources.objects); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3ab8a -> {
                            if (!page.inEnvironment()) fail("Font mapping outside environment group");
                            try {
                                pageFonts.map(field.body());
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a8fb -> {
                            if (!page.ready() || text != null || image != null)
                                fail("Unexpected image object");
                            image = new ImageObjectReader(budget,new IocaImageReader(16_000_000,true));
                        }
                        case 0xd3a8c7, 0xd3a6c3, 0xd3acc3, 0xd3a66b, 0xd3ac6b, 0xd3abfb, 0xd3a6fb, 0xd3a9c7, 0xd3eefb, 0xd3a9fb -> {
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
                        case 0xd3afc3 -> {
                            if(!page.ready() || text!=null || image!=null) fail("Unexpected image include");
                            try { marks.add(resources.include(ImageInclude.read(field.body(),page.geometry()))); }
                            catch(IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a89b -> {
                            if (!page.ready() || text != null || image != null) fail("Unsupported presentation text object");
                            text = new TextObjectReader(font,page.textGeometry(),pageFonts);
                        }
                        case 0xd3ee9b -> {
                            if (text == null) fail("Unexpected presentation text data");
                            try { text.data(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a99b -> {
                            if (text == null) fail("Unexpected end presentation text");
                            try { text.finish(marks); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                            text = null;
                        }
                        default -> fail("Unsupported field: " + Integer.toHexString(field.identifier()));
                    }
                }
                @Override public void endPage() {
                    if (!page.ready() || text != null || image != null) fail("Missing page geometry or unclosed environment");
                    try { receiver.render(new PageModel(page.geometry().width(),page.geometry().height(),marks)); } catch (IOException e) { throw new UncheckedIOException(e); }
                    page.endPage();
                    marks.clear();
                    pageFonts = null;
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
    }
    private static void fail(String message) { throw new UncheckedIOException(new IOException(message)); }
}
