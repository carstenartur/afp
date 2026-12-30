// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.Test;

/** Synthetic field sequences isolate the grammar from parameter validation. */
class GrammarStructureTest {
    private static byte[] stream(int... identifiers) throws IOException {
        var data = new ByteArrayOutputStream();
        for (int id : identifiers) new StructuredField(id, 0, 0, new byte[0]).write(data);
        return data.toByteArray();
    }

    private static void roundTrip(int... identifiers) throws IOException {
        var data = stream(identifiers);
        var in = new ByteArrayInputStream(data);
        var seen = new ByteArrayOutputStream();
        new AfpParser().parse(in, new AfpListener() {
            @Override public void field(StructuredField field) {
                try { field.write(seen); }
                catch (IOException e) { throw new UncheckedIOException(e); }
                // The unbuffered token stream reads one following field.
                assertTrue(data.length - in.available() <= seen.size() + 9,
                        "Speculative read beyond the next field");
            }
        });
        assertArrayEquals(data, seen.toByteArray());
    }

    @Test void pageAreaAndTextEnvironment() throws IOException {
        // Fig. 27 and Figs. 50-51. Text can use page or local object coordinates.
        roundTrip(0xd3a8a8, 0xd3a8af, 0xd3a8c9, 0xd3a6af, 0xd3eeee, 0xd3a66b,
                0xd3eeee, 0xd3ac6b, 0xd3b19b, 0xd3a9c9,
                0xd3a89b, 0xd3ee9b, 0xd3a99b,
                0xd3a89b, 0xd3a8c7, 0xd3a66b, 0xd3ac6b, 0xd3ab9b, 0xd3ab8a,
                0xd3abc3, 0xd3b19b, 0xd3a9c7, 0xd3ee9b, 0xd3a99b,
                0xd3a9af, 0xd3a9a8);
        roundTrip(0xd3a8a8, 0xd3a8af, 0xd3a8c9, 0xd3a6af, 0xd3ac6b,
                0xd3b19b, 0xd3a9c9, 0xd3a9af, 0xd3a9a8);
    }

    @Test void indexResourceEnvironmentAndMetadata() throws IOException {
        // Figs. 23, 25, 26, 28, 54-55. Stop metadata at its own EOC.
        roundTrip(0xd3a8a5, 0xd3a8a7, 0xd3b2a7, 0xd3a090, 0xd3b490, 0xd3a9a7,
                0xd3a8a8, 0xd3a8ad, 0xd3a090, 0xd3a892, 0xd3ee92, 0xd3a992,
                0xd3a8d9, 0xd3abc3, 0xd3abd8, 0xd3adc3, 0xd3a9d9,
                0xd3a8af, 0xd3a8c9, 0xd3a6af, 0xd3a9c9,
                0xd3a892, 0xd3a8c7, 0xd3a66b, 0xd3ac6b, 0xd3ab92, 0xd3a692, 0xd3a9c7,
                0xd3a892, 0xd3ee92, 0xd3a992, 0xd3ee92, 0xd3a992,
                0xd3a9af, 0xd3a9ad, 0xd3a9a8, 0xd3a9a5);
    }

    @Test void groupedResourcesAndInheritedMedium() throws IOException {
        // Figs. 31-34, 36 and 38. Direct BFM, BRS-wrapped bar code.
        roundTrip(0xd3a8c6, 0xd3a8cd, 0xd3a8c4, 0xd3b288, 0xd3b1af, 0xd3a688, 0xd3a9c4,
                0xd3a8cc, 0xd3a288, 0xd3a9cc, 0xd3a9cd,
                0xd3a8ce, 0xd3a8eb, 0xd3a8c7, 0xd3a66b, 0xd3ac6b, 0xd3a6eb,
                0xd3a9c7, 0xd3eeeb, 0xd3eeeb, 0xd3a9eb, 0xd3a9ce, 0xd3a9c6,
                0xd3a8a8, 0xd3a9a8);
    }

    @Test void rejectCrossedEnvironmentAndObjectEnvelopes() throws IOException {
        var input = stream(0xd3a8a8, 0xd3a8af, 0xd3a8c9, 0xd3a6af, 0xd3a9c9,
                0xd3a89b, 0xd3a8c7, 0xd3a66b, 0xd3ac6b, 0xd3b19b, 0xd3a99b,
                0xd3a9c7, 0xd3a9af, 0xd3a9a8);
        assertThrows(IOException.class, () -> new AfpParser().parse(
                new ByteArrayInputStream(input), new AfpListener() {}));
    }
}
