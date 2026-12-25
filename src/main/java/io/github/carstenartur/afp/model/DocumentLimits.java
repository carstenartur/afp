package io.github.carstenartur.afp.model;

/** Immutable cumulative resource policy; creates a fresh budget for every read. */
public record DocumentLimits(long maxPixels,long maxEncodedBytes) {
    public static final DocumentLimits DEFAULT=new DocumentLimits(100_000_000L,64_000_000L);
    public DocumentLimits {
        if(maxPixels<=0 || maxEncodedBytes<=0) throw new IllegalArgumentException("Invalid document limits");
    }
    public DocumentBudget newBudget() { return new DocumentBudget(maxPixels,maxEncodedBytes); }
}
