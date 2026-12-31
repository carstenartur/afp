// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.document.DocumentJob;
import java.io.InputStream;
import java.io.IOException;

/** Native AFP resource adapter. */
public final class PpmlAfpDecoder implements PpmlDecoders.Afp {
    @Override public DocumentJob.Source decode(InputStream input,double width,double height) throws IOException {
        return new AfpPageReader().source(input);
    }
}
