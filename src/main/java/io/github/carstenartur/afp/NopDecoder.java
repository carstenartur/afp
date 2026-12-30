// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * An explicitly selected interpretation of NOP data. Use a fresh decoder for each stream.
 * The application owns the profile, including its scope and character encoding.
 */
@FunctionalInterface
public interface NopDecoder {
    /** Ordered values may have duplicate names. Treat names and values as confidential input. */
    record Value(String profile, String name, String value) {
        public Value {
            Objects.requireNonNull(profile);
            Objects.requireNonNull(name);
            Objects.requireNonNull(value);
        }
    }

    /** Return no values for unrelated input. Reject malformed matching data without displaying it. */
    List<Value> decode(AfpScanner.Entry entry) throws IOException;

    /** Signal end of stream, including when a multi-part value has not yet been completed. */
    default void finish() throws IOException {}
}
