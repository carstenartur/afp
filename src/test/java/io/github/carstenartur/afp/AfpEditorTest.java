// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpResourcesTest.fields;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpEditorTest {
    @TempDir Path temp;
    private static final Charset CP=Charset.forName("IBM500");

    @Test void onlyExactControlBoundariesAndExpectedBytesMayChange() throws IOException {
        var prefix=fields(AfpReprintTest.START,"d3a8af","d3a8c9","d3a6af00000bb80bb800012c00012c000000",
                "d3b19b00000bb80bb800012c00012c0000","d3a9c9","d3a89b");
        var input=temp.resolve("in");
        try (var out=Files.newOutputStream(input)) {
            out.write(prefix);
            out.write(fields("d3ee9b2bd304c7003004d3005004dac1c2","d3a99b","d3a9af","d3a9a8"));
        }
        var result=temp.resolve("out");
        int command=prefix.length+19;
        for (int bad:List.of(-1,1,2,100)) {
            assertThrows(IOException.class,()->new AfpEditor().text(command+bad,CP,"AB","CD").write(input,result));
            assertFalse(Files.exists(result));
        }
        assertThrows(IOException.class,()->new AfpEditor().text(command,CP,"AZ","CD").write(input,result));
        assertThrows(IOException.class,()->new AfpEditor().text(command,CP,"AB","€€").write(input,result));
        new AfpEditor().text(command,CP,"AB","CD").write(input,result);
        var expected=Files.readAllBytes(input);
        System.arraycopy("CD".getBytes(CP),0,expected,command+2,2);
        assertArrayEquals(expected,Files.readAllBytes(result));
    }

    @Test void editTagAndRemoveOnePrivateRecord() throws IOException {
        var input=AfpReprintTest.source(temp.resolve("in"));
        long[] offsets=new long[2];
        try (var in=Files.newInputStream(input)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {
                if (e.field().identifier()==0xd3a090) offsets[0]=e.offset();
                if (e.field().identifier()==0xd3eeee && e.scope().page()==0) offsets[1]=e.offset();
            },d -> fail(d.message()));
        }
        var out=temp.resolve("out");
        new AfpEditor().tag(offsets[0],CP,"A","B","C").removeNote(offsets[1]).write(input,out);
        assertEquals(Files.size(input)-13,Files.size(out));
        assertEquals("C",AfpGroups.scan(out,CP,Set.of("TLE:A"),List.of()).getLast().attributes().get("TLE:A"));
        assertThrows(IllegalArgumentException.class,()->new AfpEditor().removeNote(0).removeNote(0));
    }

    @Test void tagUsesInheritedCcsidThenRestoresTheFallbackForTheNextGroup() throws IOException {
        var input=temp.resolve("ccsid.afp");
        var data=new ByteArrayOutputStream();
        data.write(fields(AfpReprintTest.START,"d3a8ad"+AfpReprintTest.NAME+"060100000025"));
        int first=data.size();
        String tag="d3a09005020b00c105360000c2";
        data.write(fields(tag));
        data.write(AfpReprintTest.page(1));
        data.write(fields("d3a9ad","d3a8ad"+AfpReprintTest.NAME));
        int second=data.size();
        data.write(fields(tag));
        data.write(AfpReprintTest.page(2));
        data.write(fields("d3a9ad","d3a9a8"));
        Files.write(input,data.toByteArray());
        var output=temp.resolve("corrected.afp");
        new AfpEditor().tag(first,CP,"A","B","!").tag(second,CP,"A","B","!").write(input,output);
        var groups=AfpGroups.scan(output,CP,Set.of("TLE:A"),List.of());
        assertEquals(List.of("!","!"),groups.stream().map(g->g.attributes().get("TLE:A")).toList());
        int delta=fields(tag).length-1;
        var actual=Files.readAllBytes(output);
        assertEquals("!".getBytes(Charset.forName("IBM037"))[0],actual[first+delta]);
        assertEquals("!".getBytes(CP)[0],actual[second+delta]);
    }
}
