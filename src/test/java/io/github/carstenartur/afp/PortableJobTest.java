package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.document.raster.RasterTarget;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PortableJobTest {
    private static byte[] twoPages() throws IOException {
        var page = new AfpFixtures.Page(3000,3000,300,300,List.of());
        return AfpFixtures.document(List.of(page,page));
    }

    @Test void streamsToTheCommonPdfAndRasterTargets() throws IOException {
        var reader = new AfpPageReader();
        var out = new ByteArrayOutputStream();
        var pdf = new PdfDocument(out,null);
        var input = new ByteArrayInputStream(twoPages()) {
            @Override public void close() { fail("Borrowed stream closed"); }
        };
        assertEquals(2,DocumentJob.run(reader.source(input),pdf,DocumentJob.Limits.DEFAULT).pages());
        assertTrue(out.toString(StandardCharsets.ISO_8859_1).contains("%%EOF"));
        var pages = new ArrayList<Integer>();
        var raster = new RasterTarget(72,null,null,(page,w,h,top,count,data)->{
            assertEquals(72,w);
            assertEquals(72,h);
            assertEquals(72*8,data.length);
            if (top==0) pages.add(page);
        });
        DocumentJob.run(reader.source(new ByteArrayInputStream(twoPages())),raster,
                new DocumentJob.Limits(2,1000,0,72*8*4));
        assertEquals(List.of(1,2),pages);
    }

    @Test void backendErrorPropagatesWithoutClosingInput() throws IOException {
        var input = new ByteArrayInputStream(twoPages());
        var failure = new IOException("destination");
        assertSame(failure,assertThrows(IOException.class,()->DocumentJob.run(
                new AfpPageReader().source(input),page->{throw failure;},DocumentJob.Limits.DEFAULT)));
    }

    @Test void independentSvgPerPage()throws IOException {
        var pages=new ArrayList<String>();
        var svg=new io.github.carstenartur.document.svg.SvgTarget((n,s)->{
            assertEquals(pages.size()+1,n);
            pages.add(s);
        });
        DocumentJob.run(new AfpPageReader().source(new ByteArrayInputStream(twoPages())),svg,DocumentJob.Limits.DEFAULT);
        assertEquals(2,pages.size());
        for(String s:pages)assertTrue(s.startsWith("<svg ") && s.endsWith("</svg>"));
    }
}
