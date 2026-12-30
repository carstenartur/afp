package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import io.github.carstenartur.document.DocumentJob;
import java.io.UncheckedIOException;
import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageRenderer;

/** Strict initial semantic subset with optional externally configured text metrics. */
public final class AfpPageReader implements DocumentReader {
    private final CmykTransform cmyk;
    private final FontLibrary library;
    private final OpenTypeLanguage language;
    private final io.github.carstenartur.afp.model.FontResource font;
    private final java.util.Map<Integer,io.github.carstenartur.afp.model.FontResource> localFonts;
    private final java.util.Map<String,io.github.carstenartur.afp.model.FontResource> namedFonts;
    private final io.github.carstenartur.afp.model.DocumentLimits limits;
    private final java.util.Map<String,FocaRasterFont> rasterFonts;
    public AfpPageReader() { this(io.github.carstenartur.afp.model.DocumentLimits.DEFAULT); }
    public AfpPageReader(io.github.carstenartur.afp.model.DocumentLimits limits) {
        this.cmyk=null;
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
        this.cmyk=null;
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
        this.cmyk=null;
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
        this(source,external,language,source.cmyk);
    }

    /** Use a trusted source profile for the sRGB preview of tiled IOCA images.
     * Original separations are retained. The press target requires a byte-identical output profile. */
    public AfpPageReader withCmykProfile(byte[] profile) throws IOException {
        return new AfpPageReader(this,library,language,new IccCmykTransform(profile));
    }

    private AfpPageReader(AfpPageReader source,FontLibrary external,OpenTypeLanguage language,CmykTransform transform) {
        this.cmyk=transform;
        this.language=language;
        library=java.util.Objects.requireNonNull(external);
        font=source.font;
        localFonts=source.localFonts;
        namedFonts=source.namedFonts;
        limits=source.limits;
        rasterFonts=source.rasterFonts;
    }

    /** Decode one standalone BIM through EIM, with no synthetic page. The caller owns the stream. */
    public io.github.carstenartur.afp.render.PageModel.Image readImage(InputStream input) throws IOException {
        return new StandaloneImage(limits.newBudget(),cmyk).read(input,false);
    }

    /**
     * Recover a single uncompressed, one-bit image whose zero FE92 length is followed
     * by one exact raster IPD and a separate terminator IPD. Other layouts fail.
     * Use only on known malformed input. Never used by document or library readers.
     */
    public io.github.carstenartur.afp.render.PageModel.Image recoverBilevelImage(InputStream input) throws IOException {
        return new StandaloneImage(limits.newBudget(),cmyk).read(input,true);
    }

    /** Borrow the input for one synchronous portable document job. */
    public DocumentJob.Source source(InputStream input) {
        return source(input,AfpResourceLibrary.EMPTY,0);
    }

    public DocumentJob.Source source(InputStream input, AfpResourceLibrary resources, double normalWidthPt) {
        java.util.Objects.requireNonNull(input);
        java.util.Objects.requireNonNull(resources);
        return sink -> read(input,PageRenderer.to(sink),resources,normalWidthPt);
    }

    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        read(input, receiver, AfpResourceLibrary.EMPTY);
    }

    /** Resolve explicit resource files before scanning the document. */
    public void read(InputStream input, PageRenderer receiver, AfpResourceLibrary external) throws IOException {
        read(input,receiver,external,0);
    }

    /** Fallback normal GOCA line width in points. Zero selects one GPS unit. */
    public void read(InputStream input, PageRenderer receiver, AfpResourceLibrary external,
                     double gocaNormalWidthPt) throws IOException {
        readTracked(input, receiver, external, gocaNormalWidthPt, null);
    }

    /** Observe physical fields separately from external resources and expanded overlays. */
    void readTracked(InputStream input, PageRenderer receiver, AfpResourceLibrary external,
                     double gocaNormalWidthPt, java.util.function.Predicate<StructuredField> observer)
            throws IOException {
        GocaReader.checkWidth(gocaNormalWidthPt);
        try {
            var listener = new AfpListener() {
                private final io.github.carstenartur.afp.model.DocumentBudget budget = limits.newBudget();
                private final ExternalImageResources resources = new ExternalImageResources(budget,library,language,cmyk);
                private final FormResources forms=new FormResources(budget);
                private PageInterpreter<PageFontResources> page;
                private TextObjectReader text;

                private PageFontResources bindings() {
                    var fonts = new PageFontResources(localFonts,namedFonts,rasterFonts,budget);
                    fonts.inline(resources.fonts);
                    return fonts;
                }

                @Override public void beginPage() {
                    page = new PageInterpreter<>(forms, budget, gocaNormalWidthPt, (id,data,start,length)->{
                        var face=id==0 ? font : page.fonts.snapshot().get(id);
                        if (face==null) throw new IOException("Missing GOCA font "+id);
                        String text=face.charset().newDecoder().decode(java.nio.ByteBuffer.wrap(data,start,length)).toString();
                        return new GocaText.Run(text,face.family(),face.size(),face.size()*.6);
                    }, this::bindings,
                            resources::newImage,
                            (old, placed) -> {});
                }
                @Override public void field(StructuredField field) {
                    if (field.isNonPrinting()) return;
                    if (field.flags() != 0) fail("Unsupported structured field flags");
                    try {
                        field=forms.route(field);
                        if (field==null) return;
                        if (page != null && page.accept(field, this::field)) return;
                    } catch (IOException e) { throw new UncheckedIOException(e); }
                    if (resources.active() || field.identifier()==0xd3a8c6) {
                        try { resources.field(field); }
                        catch (IOException e) { throw new UncheckedIOException(e); }
                        return;
                    }
                    switch (field.identifier()) {
                        case 0xd3a8a8, 0xd3a9a8, 0xd3a8ad, 0xd3a9ad, 0xd3a8af, 0xd3a9af, 0xd3a090, 0xd3eeee -> { }
                        case 0xd3abc3 -> {
                            if (!page.environment.inEnvironment()) fail("MDR outside environment group");
                            try { page.fonts.mapObjects(field.body(),resources.objects); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3ab8a -> {
                            if (!page.environment.inEnvironment()) fail("Font mapping outside environment group");
                            try {
                                page.fonts.map(field.body());
                            } catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3afc3 -> {
                            if(!page.environment.ready() || text!=null) fail("Unexpected image include");
                            try { page.marks.add(resources.include(ImageInclude.read(field.body(),page.environment.geometry()))); }
                            catch(IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a89b -> {
                            if (!page.environment.ready() || text != null) fail("Unsupported presentation text object");
                            text = new TextObjectReader(font,page.environment.textGeometry(),page.fonts);
                        }
                        case 0xd3ee9b -> {
                            if (text == null) fail("Unexpected presentation text data");
                            try { text.data(field.body()); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                        }
                        case 0xd3a99b -> {
                            if (text == null) fail("Unexpected end presentation text");
                            try { text.finish(page.marks); }
                            catch (IOException e) { throw new UncheckedIOException(e); }
                            text = null;
                        }
                        default -> fail("Unsupported field: " + Integer.toHexString(field.identifier()));
                    }
                }
                @Override public void endPage() {
                    if (text != null) fail("Unclosed page object");
                    try { receiver.render(page.finish()); }
                    catch (IOException e) { throw new UncheckedIOException(e); }
                    page = null;
                }
            };
            external.apply(listener);
            new AfpParser().parse(input, observer == null ? listener : new AfpListener() {
                @Override public void beginPage() { listener.beginPage(); }
                @Override public void endPage() { listener.endPage(); }
                @Override public void field(StructuredField field) {
                    if (observer.test(field)) listener.field(field);
                }
            });
        } catch (UncheckedIOException e) { throw e.getCause(); }
    }
    private static void fail(String message) { throw new UncheckedIOException(new IOException(message)); }
}
