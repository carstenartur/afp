// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpResourcesTest.fields;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpReprintTest {
    @TempDir Path temp;
    static final String NAME="c1c2c3c4c5c6c7c8";
    static final String START="d3a8a8"+NAME+"0000";
    static byte[] page(int n) throws IOException {
        return fields("d3a8af"+NAME,"d3a8c9"+NAME,"d3a6af000009600960000100000100000000",
                "d3a9c9","d3eeee0"+n,"d3a9af");
    }

    static Path source(Path path) throws IOException {
        try(var out=Files.newOutputStream(path)) {
            out.write(fields(START,"d3a8ad"+NAME,"d3eeee99887766"));
            out.write(page(1));
            out.write(page(2));
            out.write(fields("d3a9ad","d3a8ad"+NAME,"d3a09005020b00c105360000c2"));
            out.write(page(3));
            out.write(fields("d3a9ad","d3a9a8"));
        }
        return path;
    }

    @Test void recipientExcludesOtherTagsAndNotes() throws IOException {
        var input=source(temp.resolve("in"));
        var out=temp.resolve("out");
        var job=AfpReprint.open(input);
        job.group(2).write(out);
        assertEquals(1,AfpGroups.scan(out).size());
        var expected=new ByteArrayOutputStream();
        expected.write(fields(START,"d3a8ad"+NAME,"d3a09005020b00c105360000c2"));
        expected.write(page(3));
        expected.write(fields("d3a9ad","d3a9a8"));
        assertArrayEquals(expected.toByteArray(),Files.readAllBytes(out));
        var one=temp.resolve("page");
        job.page(2).write(one);
        assertArrayEquals(page(2),Arrays.copyOfRange(Files.readAllBytes(one),19,(int)Files.size(one)-9));
        assertThrows(IllegalArgumentException.class,()->job.page(4));
        assertThrows(IllegalArgumentException.class,()->job.group(0));
    }

    @Test void modifiedSourceAndIndexFailClosed() throws IOException {
        var input=source(temp.resolve("in"));
        var part=AfpReprint.open(input).group(1);
        source(temp.resolve("control"));
        Files.write(input,fields("d3eeee"),StandardOpenOption.APPEND);
        assertThrows(IOException.class,()->part.write(temp.resolve("out")));
        assertFalse(Files.exists(temp.resolve("out")));
        Files.write(input,fields("d3a8a7"+NAME,"d3a9a7"));
        assertThrows(IOException.class,()->AfpReprint.open(input));
    }

    private static final String CP37="060100000025";
    private static final String VALUE="05020b00c1053600004f";

    private Path tagged(String file,String document,String group,String page,String tag) throws IOException {
        return Files.write(temp.resolve("tags.afp"),fields("d3a8a5"+NAME+file,START+document,"d3a8ad"+NAME+group,
                "d3a8af"+NAME+page,"d3a8c9"+NAME,"d3a6af000009600960000100000100000000",
                "d3a9c9","d3a090"+tag+VALUE,"d3a9af","d3a9ad","d3a9a8","d3a9a5"));
    }

    @Test void refuseOnlySelectionsThatLoseAnInheritedTagEncoding() throws IOException {
        var file=AfpReprint.open(tagged(CP37,"","","",""));
        var out=temp.resolve("lost.afp");
        assertThrows(IOException.class,()->file.group(1).write(out));
        assertThrows(IOException.class,()->file.page(1).write(out));
        assertThrows(IOException.class,()->AfpReprint.merge(out,file));
        assertFalse(Files.exists(out));
        var group=AfpReprint.open(tagged("","",CP37,"",""));
        assertThrows(IOException.class,()->group.page(1).write(out));
        assertFalse(Files.exists(out));
        group.group(1).write(temp.resolve("retained-group.afp"));
    }

    @Test void declarationsRetainedInTheSelectionDoNotBlockReprint() throws IOException {
        AfpReprint.open(tagged("",CP37,CP37,"","")).page(1).write(temp.resolve("same.afp"));
        AfpReprint.open(tagged(CP37,"","",CP37,"")).page(1).write(temp.resolve("page.afp"));
        AfpReprint.open(tagged("","",CP37,"",CP37)).page(1).write(temp.resolve("local.afp"));
    }
}
