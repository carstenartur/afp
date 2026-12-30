// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.*;
import io.github.carstenartur.document.desktop.*;
import io.github.carstenartur.document.pdf.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Conversion of borrowed Document Core pages. No private source labels are copied. */
public final class PpmlConversions {
    private PpmlConversions() {}

    /** A nonempty partition specifies the inclusive last page of each DOCUMENT, starting at page 1.
     * With no partition all pages belong to one document. Repeated PNG bands share an occurrence. */
    public static void proof(DocumentJob.Source source, OutputStream output, int dpi,
                             List<Integer> documentEnds) throws IOException {
        var ends=List.copyOf(documentEnds);
        int last=0;
        for (int end:ends) {
            if (end<=last) throw new IllegalArgumentException("Expected increasing page numbers");
            last=end;
        }
        var writer=new PpmlWriter();
        DocumentJob.run(source,new DocumentJob.Target() {
            int number,record;
            @Override public DocumentJob.Capabilities capabilities() {
                return new DocumentJob.Capabilities(true,true,true,true,true);
            }
            @Override public void accept(Page page) throws IOException {
                if (!ends.isEmpty() && record==ends.size()) throw new IOException("Unassigned page");
                boolean start=number==0 || record>0 && ends.get(record-1)==number;
                int width=PrintRaster.pixels(page.width(),dpi), height=PrintRaster.pixels(page.height(),dpi);
                if ((long)width*height>100_000_000) throw new IOException("Page exceeds proof budget");
                int rows=Math.min(height,Math.min(256,1_000_000/width));
                var strips=PrintRaster.bands(page,width,height,rows);
                var marks=new ArrayList<PpmlWriter.Mark>();
                for (int top=0;top<height;top+=rows) {
                    strips.readArgb(top,Math.min(rows,height-top),(y,count,pixels)->{
                        if (white(pixels,width*count)) return;
                        byte[] bytes=png(width,count,pixels);
                        int object=writer.object("image/png",bytes,page.width(),page.height()*count/height);
                        marks.add(new PpmlWriter.Mark(object,0,page.height()*(height-y-count)/height));
                    });
                }
                writer.page(page.width(),page.height(),start,marks);
                ++number;
                if (!ends.isEmpty() && ends.get(record)==number) record++;
            }
            @Override public void finish() throws IOException {
                if (record!=ends.size()) throw new IOException("Missing page in document partition");
                writer.write(output);
            }
        },DocumentJob.Limits.DEFAULT);
    }

    private static boolean white(int[] pixels,int count) {
        for (int i=0;i<count;i++) if (pixels[i]!=-1) return false;
        return true;
    }

    private static byte[] png(int width,int height,int[] pixels) throws IOException {
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,width,height,pixels,0,width);
        var bytes=new ByteArrayOutputStream();
        try (var stream=new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image,"png",stream)) throw new IOException("No PNG codec");
        }
        return bytes.toByteArray();
    }

    /** One PDF/VT recipient per nonempty PPML DOCUMENT in a single enclosing print job. */
    public static List<PdfRecord> records(PpmlJob job) throws IOException {
        var result=new ArrayList<PdfRecord>();
        var pages=job.pages();
        int start=1;
        for (int i=0;i<pages.size();i++) {
            int document=pages.get(i).document();
            if (document!=result.size()+1) throw new IOException("Empty or missing PPML document");
            if (i+1==pages.size() || document!=pages.get(i+1).document()) {
                result.add(new PdfRecord(1,start,i+1,Map.of()));
                start=i+2;
            }
        }
        if (result.isEmpty() || result.size()!=job.documentCount())
            throw new IOException("Expected one nonempty PPML document per recipient");
        return List.copyOf(result);
    }

    public static void vt1(PpmlJob job, PpmlRenderer renderer, CmykPress press, PressPdf.Settings settings,
                           OutputStream output, byte[] font, long maxBytes) throws IOException {
        var target=press.vt1(output,font,settings,maxBytes,records(job));
        DocumentJob.run(job.source(renderer),target,DocumentJob.Limits.DEFAULT);
    }
}
