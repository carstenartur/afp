package io.github.carstenartur.document.input.pdf;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.MemoryBudget;
import io.github.carstenartur.document.raster.RasterTarget;
import io.github.carstenartur.document.svg.SvgTarget;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class PdfSourceTest {
    private static byte[] example()throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var doc=new PDDocument()){
            for(int i=1;i<=2;i++){
                var page=new PDPage(new PDRectangle(36,72));
                page.setRotation(i==2?90:0);
                doc.addPage(page);
                try(var content=new PDPageContentStream(doc,page)){
                    content.setNonStrokingColor(java.awt.Color.RED);
                    content.addRect(0,0,36,72);
                    content.fill();
                    content.setNonStrokingColor(java.awt.Color.BLACK);
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),8);
                    content.newLineAtOffset(5,20);
                    content.showText("Test"+i);
                    content.endText();
                }
            }
            doc.save(bytes);
        }
        return bytes.toByteArray();
    }

    @Test void rotationAndTextAt600Dpi()throws IOException {
        var budget=new MemoryBudget(2_000_000);
        var source=new PdfSource(example(),600,2,budget);
        var limits=DocumentJob.Limits.DEFAULT;
        var target=new RasterTarget(600,null,null,(page,w,h,top,count,pixels)->{
            assertEquals(page==1?300:600,w);
            assertEquals(page==1?600:300,h);
            for(int y=0;y<count;y++)assertEquals(0xffff0000,pixels[y*w+5]);
        });
        assertEquals(2,DocumentJob.run(source,target,limits).pages());
        assertEquals(0,budget.used());
        DocumentJob.run(source,page->assertEquals(page.width()==36?"Test1":"Test2",
                page.structure().nodes().getFirst().text().strip()),limits);
        assertEquals(2,DocumentJob.run(source,new SvgTarget((n,s)->assertTrue(s.contains("data:image/png"))),limits).pages());
        assertEquals(0,budget.used());
    }

    @Test void limitsReleaseCharges()throws IOException {
        var bytes=example();
        var budget=new MemoryBudget(bytes.length+10);
        assertThrows(IllegalStateException.class,()->new PdfSource(bytes,600,2,budget).emit(p->fail()));
        assertThrows(IOException.class,()->new PdfSource(bytes,600,1,budget).emit(p->fail()));
        assertThrows(IOException.class,()->new PdfSource(bytes,72,2,new MemoryBudget(100000)).emit(p->{throw new IOException();}));
        assertEquals(0,budget.used());
    }
}
