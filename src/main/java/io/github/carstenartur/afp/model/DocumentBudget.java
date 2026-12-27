package io.github.carstenartur.afp.model;

import java.io.IOException;

/** Per-read cumulative resource budget. Not shared between document reads. */
public final class DocumentBudget {
    private final long maxPixels,maxEncodedBytes;
    private int remainingOutlineSegments;
    private long pixels,encodedBytes;
    public DocumentBudget(long maxPixels,long maxEncodedBytes) {
        this(maxPixels,maxEncodedBytes,1_000_000);
    }
    DocumentBudget(long maxPixels,long maxEncodedBytes,int maxOutlineSegments) {
        remainingOutlineSegments=maxOutlineSegments;
        if(maxPixels<=0 || maxEncodedBytes<=0) throw new IllegalArgumentException("Invalid document budget");
        this.maxPixels=maxPixels; this.maxEncodedBytes=maxEncodedBytes;
    }
    /** Bound both decoded glyph complexity and repeated vector output. */
    public void reserveOutlineSegments(int count) throws IOException {
        if (count<0 || count>remainingOutlineSegments) throw new IOException("Document outline budget exceeded");
        remainingOutlineSegments-=count;
    }
    public void reserveRaster(int width,int height) throws IOException {
        if(width<=0 || height<=0) throw new IOException("Invalid raster dimensions");
        long count=(long)width*height;
        if(count>maxPixels-pixels) throw new IOException("Document pixel budget exceeded");
        pixels+=count;
    }
    public void reserveEncodedBytes(int count) throws IOException {
        if(count<0 || count>maxEncodedBytes-encodedBytes) throw new IOException("Document encoded byte budget exceeded");
        encodedBytes+=count;
    }
}
