// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.awt.image.BufferedImage;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/** PDFBox adapter for a single, unrotated resource page. */
public final class PpmlPdfDecoder implements PpmlDecoders.Pdf {
    @Override public BufferedImage decode(byte[] data,double width,double height,int dpi) throws IOException {
        try (var pdf=Loader.loadPDF(data)) {
            if (pdf.isEncrypted() || pdf.getNumberOfPages()!=1)
                throw new IOException("expected a single unencrypted PDF page");
            var page=pdf.getPage(0);
            var box=page.getMediaBox();
            if (page.getRotation()!=0 || page.getUserUnit()!=1 ||
                    !PpmlProfile.sameDimensions(box.getWidth(),box.getHeight(),width,height) ||
                    !page.getCropBox().toString().equals(box.toString()))
                throw new IOException("PDF requires matching media, crop and Dimensions without rotation");
            return new PDFRenderer(pdf).renderImageWithDPI(0,dpi,ImageType.ARGB);
        }
    }
}
