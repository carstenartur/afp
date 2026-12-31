// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpWriterTest {
    @TempDir Path temp;

    @Test void preservesUnknownFieldsExtensionsSegmentsAndPadding() throws IOException {
        var bytes = new ByteArrayOutputStream();
        new StructuredField(0xd31234,0xa8,0xdead,new byte[]{2,42,12,0,2}).write(bytes);
        new StructuredField(0xd31234,0,0xbeef,new byte[]{3,4}).write(bytes);
        var input = Files.write(temp.resolve("in"),bytes.toByteArray());
        var output = temp.resolve("out");
        var result = AfpWriter.copy(input,output);
        assertEquals(2,result.fields());
        assertEquals(bytes.size(),result.bytes());
        assertEquals(-1,Files.mismatch(input,output));
        assertThrows(IOException.class,()->AfpWriter.copy(input,output));
        assertThrows(IOException.class,()->AfpWriter.copy(input,input));
        assertEquals(-1,Files.mismatch(input,output));
    }

    @Test void partialFieldNeverPublished() throws IOException {
        var input = Files.write(temp.resolve("in"),new byte[]{90,0,8,1,2,3,4,5,6,90});
        var output = temp.resolve("out");
        assertThrows(EOFException.class,()->AfpWriter.copy(input,output));
        try(var files = Files.list(temp)) { assertEquals(java.util.List.of(input),files.toList()); }
    }
}
