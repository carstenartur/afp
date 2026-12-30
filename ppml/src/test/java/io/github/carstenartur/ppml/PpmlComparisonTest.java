// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.*;
import java.io.*;
import java.util.*;
import static io.github.carstenartur.ppml.JobComparison.Kind.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlComparisonTest {
    private static DocumentJob.Source pages(int... ids) {
        return sink->{
            for (int id:ids) sink.accept(PpmlConversionsTest.sheet(0xff000000|id));
        };
    }
    private static DocumentJob.Source packed(int... ids) throws IOException {
        var bytes=new ByteArrayOutputStream();
        PpmlConversions.proof(pages(ids),bytes,72,List.of());
        return PpmlJob.read(new ByteArrayInputStream(bytes.toByteArray())).source();
    }

    @Test void insertedRemovedAndChanged() throws IOException {
        var result=JobComparison.compare(pages(1,2,3,4,5),packed(0,1,2,6,4),72);
        assertFalse(result.identical());
        assertEquals(List.of(INSERTED,SAME,SAME,CHANGED,SAME,REMOVED),
                result.matches().stream().map(JobComparison.Match::kind).toList());
        assertEquals(2,result.matches().get(1).right());
        assertEquals(3,result.matches().get(3).left());
        assertTrue(JobComparison.compare(pages(1,2,3),packed(1,2,3),72).identical());
    }
    @Test void reorderedAndRepeated() throws IOException {
        var moved=JobComparison.compare(pages(1,2,3),pages(3,1,2),72);
        assertEquals(1,moved.matches().stream().filter(m->m.kind()==MOVED).count());
        assertFalse(moved.identical());
        var dup=JobComparison.compare(pages(1,2,1),pages(1,1,2,1),72);
        assertEquals(3,dup.matches().stream().filter(JobComparison.Match::ambiguous).count());
        assertEquals(1,dup.matches().stream().filter(m->m.kind()==INSERTED).count());
        assertThrows(IOException.class,()->JobComparison.compare(pages(),pages(),72));
    }
}
