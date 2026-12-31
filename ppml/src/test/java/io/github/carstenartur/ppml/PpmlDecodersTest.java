// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.raster.RasterPage;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageReader;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageReaderSpi;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class PpmlDecodersTest {
    private static final PpmlRenderer RENDERER=new PpmlRenderer(144,null);

    private static PpmlJob job(String format) throws IOException {
        return PpmlResourcesTest.read(PpmlResourcesTest.REUSED.replace("image/jpeg",format));
    }
    private static void run(DocumentJob.Source source) throws IOException {
        DocumentJob.run(source,page -> RasterPage.render(page,120,90),DocumentJob.Limits.DEFAULT);
    }
    private static DocumentJob.Source one(double w,double h) {
        return sink -> sink.accept(new Page() {
            public double width() { return w; }
            public double height() { return h; }
            public void replay(Canvas canvas) {}
        });
    }

    @Test void afpIsExplicitAndChecksGeometry() throws IOException {
        var job=job("application/vnd.ibm.modcap");
        assertThrows(IOException.class,()->run(job.source(RENDERER,PpmlDecoders.NONE)));
        var decoders=new PpmlDecoders((in,w,h)->{
            assertArrayEquals(new byte[]{1,2},in.readAllBytes());
            return one(w,h);
        },null,4);
        var source=job.source(RENDERER,decoders);
        run(source);
        run(source); // a new emission resets the budget
        var shortBudget=new PpmlDecoders(decoders.afp(),null,3);
        assertThrows(IOException.class,()->run(job.source(RENDERER,shortBudget)));
        var wrong=new PpmlDecoders((in,w,h)->one(w+1,h),null);
        assertThrows(IOException.class,()->run(job.source(RENDERER,wrong)));
    }

    @Test void pdfCacheIsLocalAndCountsOnlyDecodes() throws IOException {
        var job=job("application/pdf");
        assertThrows(IOException.class,()->run(job.source(RENDERER,PpmlDecoders.NONE)));
        int[] calls={0};
        var source=job.source(RENDERER,new PpmlDecoders(null,(bytes,w,h,dpi)->{
            calls[0]++;
            assertEquals(144,dpi);
            assertArrayEquals(new byte[]{1,2},bytes);
            bytes[0]=0;
            return new BufferedImage(20,40,BufferedImage.TYPE_INT_ARGB);
        },2));
        run(source);
        assertEquals(1,calls[0]);
        run(source);
        assertEquals(2,calls[0]);
    }

    @Test void resourceBudgetSpansPagesAndFormats() throws IOException {
        var xml=PpmlProfileTest.ONE;
        var page=xml.substring(xml.indexOf("<PAGE>"),xml.indexOf("</PAGE>")+7);
        var job=PpmlResourcesTest.read(xml.replace(page,page.replace("image/jpeg","application/pdf")+
                page.replace("image/jpeg","application/vnd.ibm.modcap")));
        assertEquals(2,job.pages().size());
        var decoders=new PpmlDecoders((in,w,h)->{
            throw new AssertionError("AFP decoder invoked after budget exhaustion");
        },(bytes,w,h,dpi)->new BufferedImage(20,40,BufferedImage.TYPE_INT_ARGB),2);
        var error=assertThrows(IOException.class,()->run(job.source(RENDERER,decoders)));
        assertTrue(error.getMessage().contains("budget"));
    }

    @Test void postScriptSharesTheBudgetAcrossReplays() throws IOException {
        var renderer=new PpmlRenderer(144,(bytes,w,h)->one(w,h));
        var source=job("application/postscript").source(renderer,new PpmlDecoders(null,null,4));
        source.emit(page->{
            RasterPage.render(page,120,90);
            var error=assertThrows(IOException.class,()->RasterPage.render(page,120,90));
            assertTrue(error.getMessage().contains("budget"));
        });
    }

    @Test void mislabeledBitmapNeverProbesExternalProviders() throws IOException {
        var registry=IIORegistry.getDefaultInstance();
        var trap=new ImageReaderSpi() {
            @Override public String[] getMIMETypes() { return new String[]{"image/jpeg"}; }
            @Override public boolean canDecodeInput(Object source) { throw new AssertionError("probed"); }
            @Override public ImageReader createReaderInstance(Object e) { throw new AssertionError("created"); }
            @Override public String getDescription(Locale locale) { return "untrusted reader"; }
        };
        registry.registerServiceProvider(trap);
        try {
            var source=job("image/jpeg").source(RENDERER,PpmlDecoders.NONE);
            assertThrows(IOException.class,()->run(source));
        } finally { registry.deregisterServiceProvider(trap); }
    }
}
