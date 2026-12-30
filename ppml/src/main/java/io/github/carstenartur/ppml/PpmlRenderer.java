// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.ppml.PpmlInput.Node;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import static io.github.carstenartur.ppml.PpmlProfile.numbers;

/** PPML 3.0 §§6.1–6.4. The geometry is in points, with the origin at lower left. */
public record PpmlRenderer(int pdfDpi, PostScript postScript) {
    /** Explicit opt-in. The host must limit and isolate its interpreter. */
    @FunctionalInterface public interface PostScript {
        DocumentJob.Source decode(byte[] data,double width,double height) throws IOException;
    }
    public PpmlRenderer {
        if (pdfDpi<1 || pdfDpi>600) throw new IllegalArgumentException("Expected 1–600 dpi");
    }

    void emit(PpmlJob job, Page.Sink sink) throws IOException {
        var images=new Cache();
        for (var sheet:job.sheets) {
            sink.accept(new Page() {
                public double width() { return sheet.info().width(); }
                public double height() { return sheet.info().height(); }
                public void replay(Canvas canvas) throws IOException {
                    canvas.save();
                    try {
                        canvas.transform(1,0,0,-1,-sheet.trim()[0],sheet.trim()[3]);
                        clip(canvas,sheet.trim());
                        draw(job,sheet.page(),canvas,images);
                    } finally { canvas.restore(); }
                }
            });
        }
    }

    private static void clip(Page.Canvas canvas,double[] box) {
        canvas.clip(p -> {
            p.move(box[0],box[1]); p.line(box[2],box[1]);
            p.line(box[2],box[3]); p.line(box[0],box[3]); p.close();
        },false);
    }

    private static void view(Node n,Page.Canvas canvas) throws IOException {
        for (var v:n.children()) if (v.name().equals("VIEW")) {
            for (var child:v.children()) if (child.name().equals("CLIP_RECT"))
                clip(canvas,numbers(child,"Rectangle",4));
            for (var child:v.children()) if (child.name().equals("TRANSFORM")) {
                var m=numbers(child,"Matrix",6);
                canvas.transform(m[0],m[1],m[2],m[3],m[4],m[5]);
            }
        }
    }

    private void draw(PpmlJob job, Node n, Page.Canvas canvas, Cache images) throws IOException {
        canvas.save();
        try {
            if (n.attrs().containsKey("Position")) {
                double[] p=numbers(n,"Position",2);
                canvas.transform(1,0,0,1,p[0],p[1]);
            }
            view(n,canvas);
            for (Node c:n.children()) {
                switch(c.name()) {
                    case "MARK","OBJECT" -> draw(job,c,canvas,images);
                    case "SOURCE" -> paint(c,job.assets.get(c),canvas,images);
                    case "OCCURRENCE_REF" -> {
                        var ref=job.references.get(c);
                        canvas.save();
                        try {
                            view(ref.occurrence(),canvas);
                            draw(job,ref.content(),canvas,images);
                        } finally { canvas.restore(); }
                    }
                    default -> { /* definitions and geometry have no independent marks */ }
                }
            }
        } finally { canvas.restore(); }
    }

    private void paint(Node n,byte[] data,Page.Canvas canvas,Cache cache) throws IOException {
        if (data.length==0) return; // §7.14.4 An empty variable value has no marked points.
        double[] d=numbers(n,"Dimensions",2);
        double w=d[0],h=d[1];
        clip(canvas,new double[]{0,0,w,h});
        if (n.attrs().containsKey("ClippingBox")) clip(canvas,numbers(n,"ClippingBox",4));
        canvas.transform(1,0,0,-1,0,h);
        String format=n.attrs().get("Format");
        if (format.equals("application/postscript") || format.equals("application/vnd.ibm.modcap")) {
            if (format.equals("application/postscript") && postScript==null)
                throw n.error("7.14","PostScript requires an explicit interpreter");
            DocumentJob.Source source=format.equals("application/postscript")
                    ? postScript.decode(data.clone(),w,h)
                    : new AfpPageReader().source(new ByteArrayInputStream(data));
            int[] pages={0};
            source.emit(p -> {
                if (++pages[0]!=1 || !matches(p.width(),p.height(),w,h))
                    throw n.error("7.14","expected one page matching Dimensions");
                p.replay(canvas);
            });
            if (pages[0]!=1) throw n.error("7.14","expected exactly one page");
            return;
        }
        var image=cache.get(n,data,format,w,h);
        int cols=image.getWidth(), rows=image.getHeight();
        for (int y=0;y<rows;) {
            int strip=Math.min(rows-y,1_000_000/cols);
            canvas.save();
            try {
                canvas.transform(w,0,0,h*strip/rows,0,h*y/rows);
                canvas.pixels(cols,strip,image.getRGB(0,y,cols,strip,null,0,cols));
            } finally { canvas.restore(); }
            y+=strip;
        }
    }

    private static boolean matches(double x,double y,double w,double h) {
        return Math.abs(x-w)<0.001 && Math.abs(y-h)<0.001;
    }

    private final class Cache {
        final LinkedHashMap<Node,BufferedImage> decoded=new LinkedHashMap<>();
        long pixels;
        BufferedImage get(Node n,byte[] bytes,String format,double w,double h) throws IOException {
            var existing=decoded.get(n);
            if (existing!=null) return existing;
            BufferedImage image;
            if (format.equals("application/pdf")) {
                try (var pdf=Loader.loadPDF(bytes)) {
                    if (pdf.isEncrypted() || pdf.getNumberOfPages()!=1)
                        throw n.error("7.14","expected a single unencrypted PDF page");
                    var page=pdf.getPage(0);
                    var box=page.getMediaBox();
                    if (page.getRotation()!=0 || page.getUserUnit()!=1 ||
                            !matches(box.getWidth(),box.getHeight(),w,h) ||
                            !page.getCropBox().toString().equals(box.toString()))
                        throw n.error("7.14","PDF requires matching media, crop and Dimensions without rotation");
                    reserve(n,(int)Math.ceil(w*pdfDpi/72),(int)Math.ceil(h*pdfDpi/72));
                    image=new PDFRenderer(pdf).renderImageWithDPI(0,pdfDpi,ImageType.ARGB);
                }
            } else {
                try (var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                    var codecs=ImageIO.getImageReaders(in);
                    if (!codecs.hasNext()) throw n.error("7.14","unrecognized image");
                    var codec=codecs.next();
                    try {
                        if (!Arrays.asList(codec.getOriginatingProvider().getMIMETypes()).contains(format))
                            throw n.error("7.14","image format mismatch");
                        codec.setInput(in,false,true);
                        reserve(n,codec.getWidth(0),codec.getHeight(0));
                        if (format.equals("image/tiff") && codec.getNumImages(true)!=1)
                            throw n.error("7.14","expected single-image TIFF");
                        image=codec.read(0);
                    } finally { codec.dispose(); }
                }
            }
            decoded.put(n,image);
            pixels+=(long)image.getWidth()*image.getHeight();
            return image;
        }
        private void reserve(Node n,int w,int h) throws IOException {
            long cost=(long)w*h;
            if (w<1 || h<1 || w>16384 || h>16384 || cost>16_000_000)
                throw n.error("7.14","decoded surface exceeds limit");
            while (!decoded.isEmpty() && (pixels+cost>16_000_000 || decoded.size()>=256)) {
                var old=decoded.pollFirstEntry().getValue();
                pixels-=(long)old.getWidth()*old.getHeight();
                old.flush();
            }
        }
    }
}
