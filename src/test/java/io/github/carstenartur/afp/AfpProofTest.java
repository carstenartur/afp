// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpProofTest {
    @TempDir Path temp;

    @Test void catchesAnInvisibleMetadataChangeAndReorderedPages() throws IOException {
        var job=AfpReprint.open(AfpReprintTest.source(temp.resolve("in")));
        var order=List.of(job.group(2),job.page(1));
        var file=temp.resolve("out");
        AfpReprint.write(file,order);
        var proof=AfpReprint.verify(file,order,new AfpPageReader(),300);
        assertEquals(2,proof.pages());
        assertTrue(proof.pixels()>0);
        assertThrows(IOException.class,()->AfpReprint.verify(file,order.reversed(),new AfpPageReader(),96));
        var changed=Files.readAllBytes(file);
        changed[changed.length-19]=7;
        Files.write(file,changed);
        assertThrows(IOException.class,()->AfpReprint.verify(file,order,new AfpPageReader(),96));
    }
}
