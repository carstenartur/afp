// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpBatchTest {
    @TempDir Path temp;
    private static final Charset EBCDIC = Charset.forName("IBM500");

    private Path job(boolean duplicate) throws IOException {
        var stream = new ByteArrayOutputStream();
        stream.write(AfpScannerTest.stream(0xd3a8a8));
        var page = AfpFixtures.textPage(List.of());
        for (int i=1;i<=2;i++) {
            stream.write(AfpScannerTest.stream(0xd3a8ad));
            var tag = new StructuredField(0xd3a090,0,0,
                    HexFormat.of().parseHex("05020b00c105360000c"+i));
            tag.write(stream);
            if (duplicate) tag.write(stream);
            new StructuredField(0xd3eeee,0,0,new byte[]{42}).write(stream);
            for (int j=0;j<i;j++) stream.write(page,9,page.length-18);
            stream.write(AfpScannerTest.stream(0xd3a9ad));
        }
        stream.write(AfpScannerTest.stream(0xd3a9a8));
        return Files.write(temp.resolve("job.afp"),stream.toByteArray());
    }

    @Test void splitUsesGroupRangesAndExplicitMetadataOnly() throws IOException {
        var input = job(false);
        var groups = AfpGroups.scan(input);
        assertEquals(2,groups.size());
        assertTrue(groups.getFirst().attributes().isEmpty());
        assertEquals(3,groups.getLast().lastPage());
        var out = temp.resolve("out");
        NopDecoder decoder = entry -> List.of(new NopDecoder.Value("local","mail","../a\"b"));
        var selection = new AfpGroups.Selection(EBCDIC,Set.of("TLE:A","NOP:mail"),List.of(decoder));
        AfpBatch.split(input,out,new AfpPageReader(),AfpResourceLibrary.EMPTY,selection,null,false);
        String index = Files.readString(out.resolve("index.json"));
        assertTrue(index.contains("\"TLE:A\":\"B\""));
        assertTrue(index.contains("\"NOP:mail\":\"../a\\\"b\""));
        assertTrue(index.contains("\"sha256\""));
        assertFalse(Files.readString(out.resolve("index.csv")).contains("mail"));
        for (int i=1;i<=2;i++) {
            var bytes = Files.readAllBytes(out.resolve("part-00000"+i+".pdf"));
            var pdf = new String(bytes,java.nio.charset.StandardCharsets.ISO_8859_1);
            assertTrue(pdf.contains("/Count "+i));
            assertFalse(pdf.contains("NOP:"));
        }
        assertThrows(IOException.class, () -> AfpBatch.split(input,out,new AfpPageReader(),
                AfpResourceLibrary.EMPTY,selection,null,false));
        assertEquals(index,Files.readString(out.resolve("index.json")));
    }

    @Test void rejectsAmbiguousAndIncompleteJobs() throws IOException {
        var dup = job(true);
        assertThrows(IOException.class, () -> AfpGroups.scan(dup,EBCDIC,Set.of("TLE:A"),List.of()));
        var ungrouped = Files.write(temp.resolve("single"),AfpFixtures.textPage(List.of()));
        assertThrows(IOException.class, () -> AfpGroups.scan(ungrouped));
        var job = job(false);
        byte[] bad = Files.readAllBytes(job);
        Files.write(job,Arrays.copyOf(bad,bad.length-9));
        assertThrows(IOException.class, () -> AfpGroups.scan(job));
    }
}
