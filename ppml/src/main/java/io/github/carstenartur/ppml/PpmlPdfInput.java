// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import javax.xml.stream.*;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Local RGB proofs. Conversion accepts the Document Core PDF/VT-1 record layout only.
 * Checks the recipient partition, not ISO conformance. Isolate PDFBox for untrusted jobs.
 */
public final class PpmlPdfInput {
    private PpmlPdfInput() {}

    /** Borrow immutable PDF or PDF/VT bytes until the last replay. No recipient data is exported. */
    public static DocumentJob.Source source(byte[] pdf, int dpi) {
        return sink -> render(pdf, dpi, null, sink);
    }

    /** Emit one PPML DOCUMENT per recipient. The caller owns the destination. */
    public static void convert(byte[] pdf, OutputStream output, int dpi) throws IOException {
        var writer = new PpmlWriter();
        render(pdf, dpi, writer, null);
        writer.write(output);
    }

    private static void render(byte[] pdf, int dpi, PpmlWriter writer, Page.Sink sink) throws IOException {
        if (pdf.length == 0 || pdf.length > PpmlInput.TOTAL || dpi < 1 || dpi > 600)
            throw new IOException("Expected a PDF up to 64 MiB and 1–600 dpi");
        try (var bytes = new RandomAccessReadBuffer(pdf);
             var doc = new PDFParser(bytes).parse(false)) {
            int count = doc.getNumberOfPages();
            if (doc.isEncrypted() || count < 1 || count > 10_000)
                throw new IOException("Expected 1–10000 unencrypted PDF pages");
            var pages = new ArrayList<COSDictionary>(count);
            var unique = Collections.newSetFromMap(new IdentityHashMap<COSDictionary, Boolean>());
            long remaining = 128_000_000;
            for (var page : doc.getPages()) {
                if (pages.size() >= count || !unique.add(page.getCOSObject()))
                    throw new IOException("Ambiguous PDF page tree");
                pages.add(page.getCOSObject());
                var box = page.getCropBox();
                double w = box.getWidth(), h = box.getHeight();
                long cols = (long)Math.ceil(w * dpi / 72), rows = (long)Math.ceil(h * dpi / 72);
                if (page.getUserUnit() != 1 || !(w >= 1 && h >= 1 && w <= 100_000 && h <= 100_000)
                        || cols > 16384 || rows > 16384 || cols * rows > 16_000_000
                        || (remaining -= cols * rows) < 0)
                    throw new IOException("Unsupported PDF geometry or raster budget exceeded");
            }
            if (pages.size() != count) throw new IOException("Incomplete PDF page tree");
            BitSet starts = writer == null ? null : recipients(doc, pages);
            for (int i = 0; i < count; i++) {
                var page = doc.getPage(i);
                var box = page.getCropBox();
                boolean swap = page.getRotation() % 180 != 0;
                double w = swap ? box.getHeight() : box.getWidth();
                double h = swap ? box.getWidth() : box.getHeight();
                // PDFRenderer retains its last image. Use a fresh renderer per page.
                var image = new PDFRenderer(doc).renderImageWithDPI(i, dpi);
                try {
                    if (writer == null) sink.accept(new Proof(w, h, image));
                    else {
                        var png = new ByteArrayOutputStream();
                        try (var stream = new MemoryCacheImageOutputStream(png)) {
                            if (!ImageIO.write(image, "png", stream)) throw new IOException("Missing PNG codec");
                        }
                        if (png.size() > PpmlInput.FILE)
                            throw new IOException("Cannot encode a PPML PNG within the file limit");
                        int id = writer.object("image/png", png.toByteArray(), w, h);
                        writer.page(w, h, starts.get(i), List.of(new PpmlWriter.Mark(id, 0, 0)));
                    }
                } finally {
                    image.flush();
                }
            }
        }
    }

    private record Proof(double width, double height, BufferedImage image) implements Page {
        @Override public void replay(Canvas canvas) throws IOException {
            int w = image.getWidth(), h = image.getHeight();
            for (int y = 0; y < h;) {
                int rows = Math.min(h - y, 1_000_000 / w);
                canvas.save();
                try {
                    canvas.transform(width, 0, 0, height * rows / h, 0, height * y / h);
                    canvas.pixels(w, rows, image.getRGB(0, y, w, rows, null, 0, w));
                } finally { canvas.restore(); }
                y += rows;
            }
        }
    }

    // Mirror PdfParts. Each leaf must own exactly the next run of page references.
    private static BitSet recipients(PDDocument doc, List<COSDictionary> pages) throws IOException {
        var catalog = doc.getDocumentCatalog();
        var metadata = catalog.getMetadata();
        if (metadata == null) throw new IOException("Missing PDF/VT-1 XMP");
        try (var in = metadata.exportXMPMetadata()) { checkVersion(in); }
        if (!(catalog.getCOSObject().getDictionaryObject("DPartRoot") instanceof COSDictionary root)
                || !"DPartRoot".equals(root.getNameAsString("Type"))
                || !COSInteger.get(2).equals(root.getDictionaryObject("RecordLevel"))
                || !(root.getDictionaryObject("NodeNameList") instanceof COSArray names)
                || names.size() != 3 || !"Job".equals(names.getName(0))
                || !"Document".equals(names.getName(1)) || !"Recipient".equals(names.getName(2)))
            throw new IOException("Expected PDF/VT Job > Document > Recipient at RecordLevel 2");
        var job = part(root, root.getDictionaryObject("DPartRootNode"));
        var result = new BitSet();
        int at = 0;
        for (var document : children(job, pages.size())) {
            for (var leaf : children(document, pages.size() - at)) {
                if (at >= pages.size() || leaf.containsKey("DParts")
                        || leaf.getDictionaryObject("Start") != pages.get(at)
                        || pages.get(at).getDictionaryObject("DPart") != leaf)
                    throw new IOException("Inconsistent PDF/VT recipient start at page " + (at + 1));
                int start = at;
                result.set(at++);
                while (at < pages.size() && pages.get(at).getDictionaryObject("DPart") == leaf) at++;
                if ((at > start + 1 || leaf.containsKey("End"))
                        && leaf.getDictionaryObject("End") != pages.get(at - 1))
                    throw new IOException("Inconsistent PDF/VT recipient end at page " + at);
            }
        }
        if (at != pages.size()) throw new IOException("Incomplete PDF/VT recipient partition");
        return result;
    }

    private static COSDictionary part(COSDictionary parent, COSBase value) throws IOException {
        if (!(value instanceof COSDictionary d) || !"DPart".equals(d.getNameAsString("Type"))
                || d.getDictionaryObject("Parent") != parent)
            throw new IOException("Invalid PDF/VT DPart type or parent");
        return d;
    }

    private static List<COSDictionary> children(COSDictionary parent, int limit) throws IOException {
        if (parent.containsKey("Start") || parent.containsKey("End")
                || !(parent.getDictionaryObject("DParts") instanceof COSArray groups)
                || groups.size() == 0 || groups.size() > limit)
            throw new IOException("Expected PDF/VT DParts groups");
        var result = new ArrayList<COSDictionary>();
        for (int i = 0; i < groups.size(); i++) {
            if (!(groups.getObject(i) instanceof COSArray group) || group.size() == 0
                    || group.size() > limit - result.size())
                throw new IOException("Invalid PDF/VT DParts group");
            for (int j = 0; j < group.size(); j++) result.add(part(parent, group.getObject(j)));
        }
        return result;
    }

    private static void checkVersion(InputStream in) throws IOException {
        byte[] xml = in.readNBytes(1_048_577);
        if (xml.length > 1_048_576) throw new IOException("PDF/VT XMP exceeds 1 MiB");
        var f = XMLInputFactory.newDefaultFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        final String vt = "http://www.npes.org/pdfvt/ns/id/";
        final String rdf = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
        boolean found = false;
        try {
            var r = f.createXMLStreamReader(new ByteArrayInputStream(xml));
            int depth = 0;
            while (r.hasNext()) {
                if (r.next() == XMLStreamConstants.DTD) throw new IOException("Unexpected DTD in XMP");
                if (r.isEndElement()) depth--;
                if (!r.isStartElement()) continue;
                depth++;
                if (depth > 48 || (depth == 1 && !("adobe:ns:meta/".equals(r.getNamespaceURI())
                        && "xmpmeta".equals(r.getLocalName()))) || (depth == 2
                        && !(rdf.equals(r.getNamespaceURI()) && "RDF".equals(r.getLocalName()))))
                    throw new IOException("Unsupported PDF/VT XMP structure");
                if (vt.equals(r.getNamespaceURI()) && "GTS_PDFVTVersion".equals(r.getLocalName()))
                    throw new IOException("Expected the PDF/VT version as an XMP attribute");
                String version = r.getAttributeValue(vt, "GTS_PDFVTVersion");
                if (version == null) continue;
                if (found || depth != 3 || !rdf.equals(r.getNamespaceURI()) || !"Description".equals(r.getLocalName())
                        || !"".equals(r.getAttributeValue(rdf, "about"))
                        || !"PDF/VT-1".equals(version))
                    throw new IOException("Expected a unique PDF/VT-1 XMP identifier");
                found = true;
            }
            r.close();
        } catch (XMLStreamException ex) { throw new IOException("Invalid PDF/VT XMP", ex); }
        if (!found) throw new IOException("Missing PDF/VT-1 identifier");
    }
}
