// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpResourcesTest.fields;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpRedactionTest {
    @TempDir Path temp;
    private static final AfpPageReader READER = new AfpPageReader(
            new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()));

    @Test void newStreamContainsOnlyMaskedPixelsAndFreshEnvelopes() throws IOException {
        var input=temp.resolve("input");
        var output=temp.resolve("output");
        Files.write(input,fields(AfpReprintTest.START,"d3a8ad"+AfpReprintTest.NAME,
                "d3a09005020b00c105360000c2","d3eeee11223344","d3a8af","d3a8c9",
                "d3a6af000009600960000100000100000000","d3b19b0000096009600001000001000000",
                "d3a9c9","d3a89b","d3ee9b2bd304c7000a04d3003208dae2c5c3d9c5e3",
                "d3a99b","d3a9af","d3a9ad","d3a9a8"));
        var masks=Map.of(1,List.of(new Box(0,0,256,80),new Box(13,127,7,5),new Box(255,255,1,1)));
        var receipt=AfpRedaction.write(input,output,READER,AfpResourceLibrary.EMPTY,240,masks);
        assertEquals(Files.size(output),receipt.bytes());
        String hex=HexFormat.of().formatHex(Files.readAllBytes(output));
        for (String secret : List.of("11223344","e2c5c3d9c5e3",AfpReprintTest.NAME)) assertFalse(hex.contains(secret));
        try(var in=Files.newInputStream(output)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {
                switch (e.field().identifier()) {
                    case 0xd3a8a8,0xd3a9a8,0xd3a8af,0xd3a9af,0xd3a8c9,0xd3a9c9,0xd3a6af,
                         0xd3a8fb,0xd3a9fb,0xd3a8c7,0xd3a9c7,0xd3a66b,0xd3ac6b,0xd3a6fb,0xd3eefb -> {}
                    default -> fail("Unexpected field");
                }
            },d->fail(d.message()));
        }
        var pages=new ArrayList<PageModel>();
        try(var in=Files.newInputStream(output)) { new AfpPageReader().read(in,pages::add); }
        assertEquals(1,pages.size());
        int top=0;
        for(var mark:pages.getFirst().marks()) {
            var image=assertInstanceOf(PageModel.Image.class,mark);
            assertEquals(256,image.pixelWidth());
            for(int y=0;y<image.pixelHeight();y++,top++) {
                for(int x=0;x<256;x++) {
                    boolean black=top<80 || top>=127 && top<132 && x>=13 && x<20 || top==255 && x==255;
                    assertEquals(black ? 0xff000000 : 0xffffffff,image.pixel(y*256+x));
                }
            }
        }
        assertEquals(256,top);
    }

    @Test void rejectsMissingExtraOrInvalidMasksAndLateFailures() throws IOException {
        var job=AfpReprintTest.source(temp.resolve("in"));
        var out=temp.resolve("redacted");
        var box=List.of(new Box(0,0,1,1));
        Map<Integer,List<Box>> masks=Map.of(1,box,2,box,3,box);
        for (var plan:List.of(Map.<Integer,List<Box>>of(),Map.of(1,box),Map.of(1,box,2,box,4,box),
                Map.of(1,box,2,box,3,List.<Box>of()),Map.of(1,box,2,box,3,List.of(new Box(Integer.MAX_VALUE,0,2,2))),
                Map.of(1,box,2,box,3,List.of(new Box(0,255,1,2))),Map.of(1,box,2,box,3,box,4,box))) {
            assertThrows(IOException.class,()->AfpRedaction.write(job,out,READER,AfpResourceLibrary.EMPTY,240,plan));
            assertFalse(Files.exists(out));
        }
        for(int dpi:new int[]{0,1201}) {
            assertThrows(IOException.class,()->AfpRedaction.write(job,out,READER,AfpResourceLibrary.EMPTY,dpi,masks));
            assertFalse(Files.exists(out));
        }
        AfpRedaction.write(job,out,READER,AfpResourceLibrary.EMPTY,96,masks);
        assertTrue(Files.size(out)>0);
        Files.write(job,new byte[]{90},StandardOpenOption.APPEND);
        assertThrows(IOException.class,()->AfpRedaction.write(job,temp.resolve("bad"),READER,AfpResourceLibrary.EMPTY,96,masks));
        assertFalse(Files.exists(temp.resolve("bad")));
    }
}
