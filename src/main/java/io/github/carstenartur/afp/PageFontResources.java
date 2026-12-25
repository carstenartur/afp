package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;

/** Font mappings scoped to a single page. */
final class PageFontResources {
    private final Map<Integer,FontResource> local;
    private final Map<String,FontResource> named;
    PageFontResources(Map<Integer,FontResource> defaults, Map<String,FontResource> named) {
        this.local=new HashMap<>(defaults);
        this.named=Map.copyOf(named);
    }
    void map(byte[] body) throws IOException {
        for(var entry:CodedFontMapping.read(body,Charset.forName("IBM037")).entrySet()) {
            var resource=named.get(entry.getValue());
            if(resource==null) throw new IOException("Unresolved coded font: "+entry.getValue());
            if(local.putIfAbsent(entry.getKey(),resource)!=null)
                throw new IOException("Duplicate local font mapping: "+entry.getKey());
        }
    }
    Map<Integer,FontResource> snapshot() { return Map.copyOf(local); }
}
