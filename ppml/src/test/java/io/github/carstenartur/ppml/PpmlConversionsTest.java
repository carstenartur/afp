// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.*;
import io.github.carstenartur.document.pdf.*;
import io.github.carstenartur.document.raster.RasterPage;
import java.io.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlConversionsTest {
    static Page sheet(int color) {
        return new Page() {
            public double width() { return 64; }
            public double height() { return 320; }
            public void replay(Canvas c) {
                c.path(p -> {
                    p.move(0,0); p.line(64,0); p.line(64,256); p.line(0,256); p.close();
                },false,0xff00ff00,null,null);
                c.path(p -> {
                    p.move(20,256); p.line(64,256); p.line(64,317); p.line(20,317); p.close();
                },false,color,null,null);
            }
        };
    }

    static final DocumentJob.Source JOB=sink->{
        sink.accept(sheet(0xffff0000));
        sink.accept(sheet(0xff0000ff));
        sink.accept(sheet(0xffff0000));
    };

    static PpmlJob proof(List<Integer> ends) throws IOException {
        var out=new ByteArrayOutputStream();
        PpmlConversions.proof(JOB,out,72,ends);
        return PpmlJob.read(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test void reusedBandsAreLosslessAtOriginalResolution() throws IOException {
        var job=proof(List.of(2,3));
        assertEquals(2,job.documentCount());
        assertEquals(3,job.uniqueSources());
        assertEquals(6,job.references());
        var records=PpmlConversions.records(job);
        assertEquals(List.of(new PdfRecord(1,1,2,Map.of()),new PdfRecord(1,3,3,Map.of())),records);
        var original=new ArrayList<int[]>();
        JOB.emit(page->original.add(RasterPage.render(page,64,320)));
        job.source().emit(page->assertArrayEquals(original.removeFirst(),RasterPage.render(page,64,320)));
        assertTrue(original.isEmpty());
        assertEquals(1,proof(List.of()).documentCount());
        assertThrows(IOException.class,()->proof(List.of(2)));
        assertThrows(IOException.class,()->proof(List.of(4)));
        assertThrows(IllegalArgumentException.class,()->proof(List.of(2,2)));
    }

    @Test void embeddedSinglePagePdf() throws IOException {
        var bytes=new ByteArrayOutputStream();
        DocumentJob.run(s->s.accept(sheet(0xffff0000)),new PdfDocument(bytes,null),DocumentJob.Limits.DEFAULT);
        var writer=new PpmlWriter();
        int id=writer.object("application/pdf",bytes.toByteArray(),64,320);
        writer.page(64,320,true,List.of(new PpmlWriter.Mark(id,0,0)));
        var archive=new ByteArrayOutputStream();
        writer.write(archive);
        var job=PpmlJob.read(new ByteArrayInputStream(archive.toByteArray()));
        var pdf=new ByteArrayOutputStream();
        DocumentJob.run(job.source(),new PdfDocument(pdf,null),DocumentJob.Limits.DEFAULT);
        try (var doc=Loader.loadPDF(pdf.toByteArray())) {
            assertEquals(1,doc.getNumberOfPages());
            var bitmap=new org.apache.pdfbox.rendering.PDFRenderer(doc).renderImage(0);
            assertEquals(0xff00ff00,bitmap.getRGB(40,120));
            assertEquals(0xffff0000,bitmap.getRGB(40,300));
        }
    }
}
