// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.*;
import java.util.*;
import java.util.zip.ZipInputStream;
import io.github.carstenartur.document.raster.RasterPage;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlWriterTest {
    @Test void reuseAcrossRecipients() throws IOException {
        var file=new ByteArrayOutputStream();
        var writer=new PpmlWriter();
        byte[] png=PpmlRendererTest.image("png");
        int logo=writer.object("image/png",png,12,12);
        assertEquals(logo,writer.object("image/png",png.clone(),12,12));
        writer.page(80,60,true,List.of(new PpmlWriter.Mark(logo,0,0)));
        writer.page(80,60,false,List.of(new PpmlWriter.Mark(logo,10,20)));
        writer.page(80,60,true,List.of());
        writer.write(file);
        var job=PpmlJob.read(new ByteArrayInputStream(file.toByteArray()));
        assertEquals(List.of(1,1,2),job.pages().stream().map(PpmlJob.PageInfo::document).toList());
        assertEquals(1,job.uniqueSources());
        assertEquals(2,job.references());
        var counts=new ArrayList<Long>();
        job.source().emit(page->counts.add(Arrays.stream(RasterPage.render(page,80,60))
                .filter(p->p!=-1).count()));
        assertEquals(List.of(144L,144L,0L),counts);
        try (var zip=new ZipInputStream(new ByteArrayInputStream(file.toByteArray()))) {
            assertEquals("job.ppml",zip.getNextEntry().getName());
            assertEquals("images/r1.png",zip.getNextEntry().getName());
            assertArrayEquals(png,zip.readAllBytes());
            assertNull(zip.getNextEntry());
        }
    }

    @Test void rejectBadPageAndUnknownContent() throws IOException {
        var writer=new PpmlWriter();
        assertThrows(IllegalArgumentException.class,()->writer.page(0,12,true,List.of()));
        assertThrows(IllegalArgumentException.class,()->writer.page(12,12,true,List.of(new PpmlWriter.Mark(8,0,0))));
        assertThrows(IOException.class,()->writer.write(new ByteArrayOutputStream()));
        assertThrows(IllegalArgumentException.class,()->writer.object("other",new byte[]{1},1,1));
    }
}
