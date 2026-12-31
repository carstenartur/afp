// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpAssemblyTest {
    @TempDir Path temp;

    @Test void documentMergeAndExplicitOrder() throws IOException {
        var a=AfpReprint.open(AfpReprintTest.source(temp.resolve("a")));
        var b=AfpReprint.open(AfpReprintTest.source(temp.resolve("b")));
        var out=temp.resolve("out");
        AfpReprint.write(out,List.of(a.group(2),b.group(1),a.group(1)));
        assertEquals(List.of(1,2,4),AfpGroups.scan(out).stream().map(AfpGroups.Group::firstPage).toList());
        assertEquals(List.of(3,1,2,1,2),notes(out));
        var merged=temp.resolve("merged");
        AfpReprint.merge(merged,a,b);
        assertEquals(List.of(1,2,3,1,2,3),notes(merged));
        assertEquals(2,AfpReprint.open(merged).documents().size());
        assertThrows(IllegalArgumentException.class,()->AfpReprint.write(temp.resolve("empty"),List.of()));
    }

    private static List<Integer> notes(Path job) throws IOException {
        var notes=new ArrayList<Integer>();
        try (var in=Files.newInputStream(job)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {
                if (e.scope().page()>0 && e.field().identifier()==0xd3eeee) notes.add((int)e.field().body()[0]);
            },d -> fail(d.message()));
        }
        return notes;
    }
}
