package io.github.carstenartur.afp.model;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Typed, bounded registry with explicit duplicate and missing-resource failures. */
public final class ResourceRegistry<T> {
    private final Map<String,T> entries = new HashMap<>();
    private final int limit;
    public ResourceRegistry(int limit) {
        if (limit < 1) throw new IllegalArgumentException("Invalid resource limit");
        this.limit = limit;
    }
    public void register(String id, T resource) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(resource);
        if (id.isBlank()) throw new IllegalArgumentException("Empty resource identifier");
        if (entries.containsKey(id)) throw new IllegalArgumentException("Duplicate resource: " + id);
        if (entries.size() >= limit) throw new IllegalStateException("Resource limit exceeded");
        entries.put(id, resource);
    }
    public T require(String id) {
        T resource = entries.get(Objects.requireNonNull(id));
        if (resource == null) throw new IllegalArgumentException("Missing resource: " + id);
        return resource;
    }
    public int size() { return entries.size(); }
}
