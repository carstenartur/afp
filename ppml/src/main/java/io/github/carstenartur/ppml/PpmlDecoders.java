// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.DocumentJob;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * Trusted resource decoders. Null disables a format. PostScript remains a
 * separate opt-in on PpmlRenderer. Each source emission has a fresh budget
 * for encoded bytes submitted to decoders, including repeated invocations.
 * Hosts must bound the decoders' own work and memory usage.
 */
public record PpmlDecoders(Afp afp, Pdf pdf, long byteBudget) {
    public static final long DEFAULT_MAX_DECODE_BYTES = 512L << 20;
    public static final PpmlDecoders NONE = new PpmlDecoders(null,null);
    public PpmlDecoders(Afp afp,Pdf pdf) {
        this(afp,pdf,DEFAULT_MAX_DECODE_BYTES);
    }
    public PpmlDecoders {
        if (byteBudget<0) throw new IllegalArgumentException("Expected a non-negative byte budget");
    }

    /** Default adapters used by PpmlJob.source(). */
    public static PpmlDecoders standard() {
        return new PpmlDecoders(new PpmlAfpDecoder(),new PpmlPdfDecoder());
    }

    /** Supply exactly one page. The renderer checks its dimensions in points. */
    @FunctionalInterface public interface Afp {
        DocumentJob.Source decode(InputStream input,double width,double height) throws IOException;
    }

    /** Check the PDF page geometry in points and render one page at the supplied resolution. */
    @FunctionalInterface public interface Pdf {
        BufferedImage decode(byte[] data,double width,double height,int dpi) throws IOException;
    }
}
