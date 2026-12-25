package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;

/** Font mappings scoped to a single page. */
final class PageFontResources {
    private Map<Integer,FontResource> local;
    private boolean mutable;
    private InlineFonts inline;
    void inline(InlineFonts fonts) { inline=fonts; }
    private final Map<String,FontResource> named;
    private final Map<String,FocaRasterFont> rasterFonts;
    private final Map<Integer,FocaFace> selected=new HashMap<>();
    private final io.github.carstenartur.afp.model.DocumentBudget budget;
    void configure(PtocaTextInterpreter interpreter) {
        interpreter.localFonts(snapshot());
        interpreter.nativeFonts(Map.copyOf(selected),budget);
    }
    PageFontResources(Map<Integer,FontResource> defaults, Map<String,FontResource> named,
                      Map<String,FocaRasterFont> rasterFonts, io.github.carstenartur.afp.model.DocumentBudget budget) {
        this.local=Map.copyOf(defaults);
        this.named=Map.copyOf(named);
        this.rasterFonts=rasterFonts;
        this.budget=budget;
    }
    PageFontResources(Map<Integer,FontResource> defaults, Map<String,FontResource> named) {
        this(defaults,named,Map.of(),io.github.carstenartur.afp.model.DocumentLimits.DEFAULT.newBudget());
    }
    void map(byte[] body) throws IOException {
        var mappings=CodedFontMapping.readReferences(body,Charset.forName("IBM037"));
        if (!mutable) {
            local = new HashMap<>(local);
            mutable = true;
        }
        for(var entry:mappings.entrySet()) {
            String key = switch (entry.getValue()) {
                case CodedFontMapping.CodedFontReference coded -> coded.name();
                case CodedFontMapping.CharacterSetReference pair -> pair.characterSet() + "/" + pair.codePage()
                        + (pair.section() == null || pair.section() == 0 ? "" : "/" + pair.section());
            };
            if (selected.containsKey(entry.getKey()) || local.containsKey(entry.getKey()))
                throw new IOException("Duplicate local font mapping: "+entry.getKey());
            FocaFace raster=inline==null ? null : inline.resolve(key);
            if (raster==null) raster=rasterFonts.get(key);
            if (raster!=null) {
                selected.put(entry.getKey(),raster);
                continue;
            }
            var resource=named.get(key);
            if(resource==null) throw new UnresolvedFontException(key);
            local.put(entry.getKey(),resource);
        }
    }
    Map<Integer,FontResource> snapshot() { return mutable ? Map.copyOf(local) : local; }
}
