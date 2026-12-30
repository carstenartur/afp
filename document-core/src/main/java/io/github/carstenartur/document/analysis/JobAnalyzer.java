// SPDX-License-Identifier: MIT
package io.github.carstenartur.document.analysis;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.raster.RasterPage;
import java.io.IOException;
import java.util.function.Consumer;

/** Synchronous, strip-based job scan. Discard streamed results on failure. */
public final class JobAnalyzer {
    private JobAnalyzer() {}

    @FunctionalInterface public interface Raster {
        RasterPage.BandReader bands(Page page,int width,int height,int rows);
    }
    public static DocumentJob.Usage scan(DocumentJob.Source source, DocumentJob.Limits limits,
                                          int columns,int rows, Consumer<PrintJob.Side> sink) throws IOException {
        return scan(source,limits,columns,rows,0,RasterPage.BandReader::new,sink);
    }

    /** With positive dpi, size each page independently. Otherwise use the fixed device. */
    public static DocumentJob.Usage scan(DocumentJob.Source source, DocumentJob.Limits limits,
            int columns,int rows,int dpi,Raster raster,Consumer<PrintJob.Side> sink) throws IOException {
        if (dpi<0 || dpi>1200) throw new IllegalArgumentException("Invalid dpi");
        return DocumentJob.run(source,new DocumentJob.Target() {
            private int number;
            private double lastWidth, lastHeight;
            private long start;
            private long pixels = 2_000_000_000L;
            @Override public DocumentJob.Capabilities capabilities() {
                return new DocumentJob.Capabilities(true,true,true,true,true);
            }
            @Override public void begin(DocumentJob.Limits bounds) { start=System.nanoTime(); }
            @Override public void accept(Page page) throws IOException {
                long time = System.nanoTime()-start;
                int w = dpi==0 ? columns : dimension(page.width(),dpi);
                int h = dpi==0 ? rows : dimension(page.height(),dpi);
                if (w<1 || h<1 || (pixels-=(long)w*h)<0) throw new IOException("Job analysis pixel limit");
                boolean resized=number>0 && (Double.compare(lastWidth,page.width())!=0
                        || Double.compare(lastHeight,page.height())!=0);
                lastWidth=page.width();
                lastHeight=page.height();
                sink.accept(inspect(page,++number,w,h,time,raster,limits.bandBytes(),resized));
                start=System.nanoTime();
            }
        },limits);
    }

    private static int dimension(double points,int dpi) throws IOException {
        double n=points*dpi/72;
        if (!(n>0 && n<=16384)) throw new IOException("Invalid media size");
        return Math.max(1,(int)Math.round(n));
    }
    public static PrintJob.Side inspect(Page page,int number,int columns,int rows,long nanos) throws IOException {
        return inspect(page,number,columns,rows,nanos,RasterPage.BandReader::new,4_000_000,false);
    }
    private static PrintJob.Side inspect(Page page,int number,int width,int height,long nanos,Raster raster,
                                         int bytes,boolean resized) throws IOException {
        if (width<1 || height<1 || width>16384 || height>32768 || (long)width*height>100_000_000
                || bytes/4<width) throw new IOException("Invalid analysis raster");
        var inventory = new PageInventory();
        page.replay(inventory);
        var resources=inventory.resources(page.structure().nodes().size());
        int rows=Math.min(height,Math.min(192,bytes/4/width));
        var surface=new Surface();
        long start=System.nanoTime();
        var strips=raster.bands(page,width,height,rows);
        for (int top=0; top<height; top+=rows)
            strips.readArgb(top,Math.min(rows,height-top),(y,count,pixels)->surface.add(pixels,width*count));
        long rasterTime=System.nanoTime()-start;
        var coverage=surface.result();
        var findings=new java.util.ArrayList<>(inventory.report(coverage));
        if (resized) findings.add(new PrintJob.Finding(PrintJob.Severity.INFO,"MEDIA_CHANGE",
                "Page size differs from preceding page",-1));
        return new PrintJob.Side(number,page.width(),page.height(),resources,coverage,nanos,rasterTime,findings);
    }
}
