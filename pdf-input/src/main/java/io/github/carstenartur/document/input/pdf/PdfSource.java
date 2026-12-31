package io.github.carstenartur.document.input.pdf;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.MemoryBudget;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.structure.Structure;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.Objects;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

/** JVM preview adapter. The caller lends immutable PDF bytes until emit returns.
 * The budget covers input, RGB surface and transfer strips, excluding PDFBox internals. */
public record PdfSource(byte[] input, int dpi, int maxPages, MemoryBudget memory) implements DocumentJob.Source {
    public PdfSource {
        Objects.requireNonNull(memory);
        if(input.length==0 || dpi<1 || dpi>2400 || maxPages<1)throw new IllegalArgumentException();
    }

    @Override public void emit(Page.Sink receiver)throws IOException {
        try(var bytes=memory.lease()){
            bytes.require(input.length);
            try(var doc=Loader.loadPDF(input)){
                if(doc.isEncrypted() || doc.getNumberOfPages()>maxPages || doc.getNumberOfPages()==0)
                    throw new IOException("Unsupported PDF or page count");
                for(int i=0;i<doc.getNumberOfPages();i++){
                    var page=doc.getPage(i);
                    var box=page.getCropBox();
                    if(page.getUserUnit()!=1)throw new IOException("Unsupported PDF user unit");
                    boolean swap=page.getRotation()%180!=0;
                    double w=swap?box.getHeight():box.getWidth(),h=swap?box.getWidth():box.getHeight();
                    float scale=dpi/72f;
                    int cols=Math.max(1,(int)Math.ceil((float)w*scale));
                    int rows=Math.max(1,(int)Math.ceil((float)h*scale));
                    if(!(w>0 && h>0) || cols>100000 || rows>100000 || (long)cols*rows>Integer.MAX_VALUE)
                        throw new IOException("Invalid PDF page size");
                    try(var surface=memory.lease()){
                        surface.require(4L*cols*(rows+Math.min(rows,128)));
                        // PDFRenderer keeps a reference to its last image. Scope it to one page.
                        BufferedImage image=new PDFRenderer(doc).renderImage(i,scale);
                        try {
                            receiver.accept(new Preview(w,h,image,doc,i+1));
                        } finally { image.flush(); }
                    }
                }
            }
        }
    }

    private record Preview(double width,double height,BufferedImage image,PDDocument doc,int number) implements Page {
        @Override public void replay(Canvas canvas)throws IOException {
            int w=image.getWidth(),h=image.getHeight();
            int step=Math.min(128,1_000_000/w);
            for(int y=0;y<h;y+=step){
                int n=Math.min(step,h-y);
                canvas.save();
                try {
                    canvas.transform(width,0,0,height*n/h,0,height*y/h);
                    canvas.pixels(w,n,image.getRGB(0,y,w,n,null,0,w));
                } finally { canvas.restore(); }
            }
        }

        @Override public Structure structure(){
            try {
                var text=new StringBuilder();
                // Capture mapped glyphs before layout heuristics split rotated lines.
                var stripper=new PDFTextStripper(){
                    @Override protected void processTextPosition(org.apache.pdfbox.text.TextPosition position){
                        String value=position.getUnicode();
                        if(value==null)throw new IllegalArgumentException("Unmapped PDF glyph");
                        if(value.length()>1_000_000-text.length())throw new IllegalStateException("PDF text limit");
                        text.append(value);
                    }
                };
                stripper.setStartPage(number);
                stripper.setEndPage(number);
                stripper.writeText(doc,Writer.nullWriter());
                return text.isEmpty()?Structure.NONE:Structure.mapped(List.of(text.toString()));
            } catch(IOException e){ throw new java.io.UncheckedIOException(e); }
        }
    }
}
