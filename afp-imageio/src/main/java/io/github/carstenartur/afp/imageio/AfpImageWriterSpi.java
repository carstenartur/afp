// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import java.util.Locale;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.spi.ImageWriterSpi;
import javax.imageio.stream.ImageOutputStream;

public final class AfpImageWriterSpi extends ImageWriterSpi {
    public AfpImageWriterSpi() {
        super("AFP for Java", "0.1.0-SNAPSHOT", new String[]{"AFP", "afp", "MO:DCA"},
                new String[]{"afp", "modca"}, new String[]{"image/x-afp"},
                AfpImageWriter.class.getName(), new Class<?>[]{ImageOutputStream.class},
                new String[]{AfpImageReaderSpi.class.getName()},
                false, null, null, null, null, false, null, null, null, null);
    }

    @Override public boolean canEncodeImage(ImageTypeSpecifier type) {
        return type.getColorModel().getNumComponents() <= 5;
    }
    @Override public AfpImageWriter createWriterInstance(Object extension) { return new AfpImageWriter(this); }
    @Override public String getDescription(Locale locale) { return "Multipage raster AFP print stream"; }
}
