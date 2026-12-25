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
    private final Map<String,FontResource> named;
    PageFontResources(Map<Integer,FontResource> defaults, Map<String,FontResource> named) {
        this.local=Map.copyOf(defaults);
        this.named=Map.copyOf(named);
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
            var resource=named.get(key);
            if(resource==null) throw new IOException("Unresolved coded font: "+key);
            if(local.putIfAbsent(entry.getKey(),resource)!=null)
                throw new IOException("Duplicate local font mapping: "+entry.getKey());
        }
    }
    Map<Integer,FontResource> snapshot() { return mutable ? Map.copyOf(local) : local; }
}
