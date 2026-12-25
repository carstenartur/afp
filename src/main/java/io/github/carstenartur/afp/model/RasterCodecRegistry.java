package io.github.carstenartur.afp.model;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/** Immutable registry of explicitly selected raster codecs. Keys are adapter-defined identifiers. */
public final class RasterCodecRegistry<K> {
    private final Map<K,RasterCodec> codecs;
    public RasterCodecRegistry(Map<K,RasterCodec> codecs) {
        this.codecs=Map.copyOf(codecs);
    }
    public RasterCodec require(K key) throws IOException {
        var codec=codecs.get(Objects.requireNonNull(key));
        if(codec==null) throw new IOException("Unsupported raster codec: "+key);
        return codec;
    }
}
