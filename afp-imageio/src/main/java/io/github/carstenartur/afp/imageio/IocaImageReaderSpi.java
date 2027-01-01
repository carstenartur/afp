// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.io.IOException;
import java.util.Locale;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

/** Independent BIM to EIM object, at native pixel dimensions. */
public final class IocaImageReaderSpi extends ImageReaderSpi {
    public IocaImageReaderSpi() {
        super("AFP for Java", "0.1.1-SNAPSHOT", new String[]{"IOCA", "ioca", "BIM"},
                new String[]{"ioca", "bim"}, new String[]{"image/x-ioca"},
                AfpImageReader.class.getName(), new Class<?>[]{ImageInputStream.class}, null,
                false, null, null, null, null, true, null, null, null, null);
    }

    @Override public boolean canDecodeInput(Object source) throws IOException {
        return AfpImageReaderSpi.signature(source) == 0xfb;
    }

    @Override public AfpImageReader createReaderInstance(Object extension) { return new AfpImageReader(this); }
    @Override public String getDescription(Locale locale) { return "Standalone IOCA image (BIM to EIM)"; }
}
