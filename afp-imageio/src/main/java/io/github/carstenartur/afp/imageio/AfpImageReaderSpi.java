// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.io.IOException;
import java.util.Locale;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

/** Inspect only the first structured field. Never resolve a file name or consume caller data. */
public final class AfpImageReaderSpi extends ImageReaderSpi {
    public AfpImageReaderSpi() {
        super("AFP for Java", "0.1.1-SNAPSHOT", new String[]{"AFP", "afp", "MO:DCA"},
                new String[]{"afp", "modca"}, new String[]{"image/x-afp"},
                AfpImageReader.class.getName(), new Class<?>[]{ImageInputStream.class},
                new String[]{AfpImageWriterSpi.class.getName()},
                false, null, null, null, null, true, null, null, null, null);
    }

    static int signature(Object source) throws IOException {
        if (!(source instanceof ImageInputStream in)) return -1;
        in.mark();
        try {
            if (in.read() != 0x5a) return -1;
            int hi = in.read(), lo = in.read();
            int length = (hi << 8) | lo;
            if (length < 8 || length > 32767 || in.read() != 0xd3 || in.read() != 0xa8) return -1;
            int category = in.read();
            if (in.read() != 0 || in.read() < 0 || in.read() < 0) return -1;
            if (length > 8) {
                in.seek(in.getStreamPosition() + length - 9);
                if (in.read() < 0) return -1;
            }
            return category;
        } finally {
            in.reset();
        }
    }

    @Override public boolean canDecodeInput(Object source) throws IOException {
        return switch (signature(source)) {
            case 0xa5, 0xa8, 0xa7, 0xc6 -> true;
            default -> false;
        };
    }

    @Override public AfpImageReader createReaderInstance(Object extension) { return new AfpImageReader(this); }
    @Override public String getDescription(Locale locale) { return "Advanced Function Presentation print stream"; }
}
