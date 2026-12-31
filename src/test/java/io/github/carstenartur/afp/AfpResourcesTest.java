// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpResourcesTest {
    @TempDir Path temp;
    private static final String NAME = "e2f1c3d6c4c5d8d9";

    static byte[] fields(String... data) throws IOException {
        var out = new ByteArrayOutputStream();
        for (String item : data) new StructuredField(Integer.parseInt(item.substring(0,6),16),
                0,0,HexFormat.of().parseHex(item.substring(6))).write(out);
        return out.toByteArray();
    }

    @Test void embedOnlyWhatIsUsedThenExportTheGroup() throws IOException {
        var job = Files.write(temp.resolve("job"),fields("d3a8a8"+NAME+"0000","d3a8af"+NAME,
                "d3a8c9"+NAME,"d3a6af000009600960000700000900000000","d3a9c9",
                "d3af5f"+NAME+"0000780000f0","d3a9af","d3a9a8"));
        var packed = temp.resolve("packed");
        assertThrows(IOException.class,()->AfpResources.embed(job,AfpResourceLibrary.EMPTY,packed));
        assertFalse(Files.exists(packed));
        var external = AfpResourceLibrary.read(new ByteArrayInputStream(fields(
                "d3a85f"+NAME,"d3a95f"+NAME,"d3a85fc1c2c3c4c5c6c7c8","d3a95f")));
        AfpResources.embed(job,external,packed);
        var group = temp.resolve("group");
        assertEquals(6,AfpResources.export(packed,AfpResourceLibrary.EMPTY,group).fields());
        try (var in = Files.newInputStream(group)) {
            var again = AfpResourceLibrary.read(in);
            AfpResources.embed(job,again,temp.resolve("second"));
            assertEquals(-1,Files.mismatch(packed,temp.resolve("second")));
        }
    }

    @Test void mergingDeduplicatesIdenticalSegmentsButRefusesDifferentBytesForOneName() throws IOException {
        var job=Files.write(temp.resolve("job"),fields("d3a8a8"+NAME+"0000","d3a8af"+NAME,
                "d3a8c9"+NAME,"d3a6af000009600960000700000900000000","d3a9c9",
                "d3af5f"+NAME+"0000780000f0","d3a9af","d3a9a8"));
        var first=AfpReprint.open(job,AfpResourceLibrary.read(new ByteArrayInputStream(
                ResourceLibraryTest.segment("210400000000810400640064"))));
        var second=AfpReprint.open(job,AfpResourceLibrary.read(new ByteArrayInputStream(
                ResourceLibraryTest.segment("210400000000810400320064"))));
        var combined=temp.resolve("combined");
        var ex=assertThrows(IOException.class,()->AfpReprint.merge(combined,first,second));
        assertTrue(ex.getMessage().contains("Duplicate AFP resource"),ex.getMessage());
        assertFalse(Files.exists(combined));
        AfpReprint.merge(combined,first,first);
        assertEquals(2,AfpReprint.open(combined).pages());
        assertEquals(24,AfpResources.export(combined,AfpResourceLibrary.EMPTY,temp.resolve("group")).fields());
    }
}
