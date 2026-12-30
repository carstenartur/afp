// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.raster.RasterPage;
import java.io.*;
import java.util.*;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

final class PpmlPdfInputTest {
    private static COSDictionary child(COSDictionary parent) {
        var d = new COSDictionary();
        d.setName("Type", "DPart");
        d.setItem("Parent", parent);
        return d;
    }

    private static void children(COSDictionary parent, COSDictionary... parts) {
        var group = new COSArray();
        for (var part : parts) group.add(part);
        var groups = new COSArray();
        groups.add(group);
        parent.setItem("DParts", groups);
    }

    // Synthetic structural fixture. The XMP identifier is not proof of PDF/X or VT conformance.
    private static byte[] fixture(String change) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var doc = new PDDocument()) {
            for (int i = 0; i < 3; i++) {
                var page = new PDPage(new PDRectangle(48, 32));
                doc.addPage(page);
                try (var c = new PDPageContentStream(doc, page)) {
                    c.setNonStrokingColor(1f, 0f, 0f);
                    c.addRect(1, 2, 8, 8);
                    c.fill();
                }
            }
            var meta = new PDMetadata(doc);
            String xmp = """
                    <x:xmpmeta xmlns:x="adobe:ns:meta/">
                      <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                        <rdf:Description rdf:about="" xmlns:vt="http://www.npes.org/pdfvt/ns/id/"
                            vt:GTS_PDFVTVersion="PDF/VT-1"/>
                      </rdf:RDF>
                    </x:xmpmeta>""";
            if (change.equals("version")) xmp = xmp.replace("VT-1", "VT-2");
            if (change.equals("subject")) xmp = xmp.replace("about=\"\"", "about=\"other\"");
            if (change.equals("DTD")) xmp = "<!DOCTYPE xmpmeta>" + xmp;
            meta.importXMPMetadata(xmp.getBytes(UTF_8));
            var catalog = doc.getDocumentCatalog();
            catalog.setMetadata(meta);
            var root = new COSDictionary();
            catalog.getCOSObject().setItem("DPartRoot", root);
            root.setName("Type", "DPartRoot");
            root.setInt("RecordLevel", 2);
            var names = new COSArray();
            for (String name : List.of("Job", "Document", "Recipient")) names.add(COSName.getPDFName(name));
            root.setItem("NodeNameList", names);
            var job = child(root);
            root.setItem("DPartRootNode", job);
            var document = child(job);
            children(job, document);
            var a = child(document);
            var b = child(document);
            children(document, a, b);
            a.setItem("Start", doc.getPage(0));
            a.setItem("End", doc.getPage(1));
            b.setItem("Start", doc.getPage(2));
            for (int i = 0; i < 3; i++) doc.getPage(i).getCOSObject().setItem("DPart", i < 2 ? a : b);
            switch (change) {
                case "plain" -> {
                    catalog.setMetadata(null);
                    catalog.getCOSObject().removeItem(COSName.getPDFName("DPartRoot"));
                    for (var page : doc.getPages()) page.getCOSObject().removeItem(COSName.getPDFName("DPart"));
                }
                case "encrypted" -> doc.protect(new StandardProtectionPolicy("owner", "", new AccessPermission()));
                case "huge" -> doc.getPage(0).setMediaBox(new PDRectangle(5000, 5000));
                case "start" -> b.setItem("Start", doc.getPage(1));
                case "end" -> a.setItem("End", doc.getPage(2));
                case "owner" -> doc.getPage(1).getCOSObject().setItem("DPart", b);
                case "parent" -> b.setItem("Parent", job);
                case "order" -> children(document, b, a);
                case "partial" -> children(document, a);
                case "level" -> root.setInt("RecordLevel", 1);
                case "valid", "version", "DTD", "subject" -> { }
                default -> throw new AssertionError(change);
            }
            doc.save(out);
        }
        return out.toByteArray();
    }

    @Test void preservesRecipientBoundariesAndRenderedPixels() throws IOException {
        var out = new ByteArrayOutputStream();
        PpmlPdfInput.convert(fixture("valid"), out, 72);
        var job = PpmlJob.read(new ByteArrayInputStream(out.toByteArray()));
        assertEquals(List.of(1, 1, 2), job.pages().stream().map(PpmlJob.PageInfo::document).toList());
        assertEquals(1, job.uniqueSources());
        var proof = new ArrayList<int[]>();
        job.source().emit(page -> proof.add(RasterPage.render(page, 48, 32)));
        assertEquals(0xffff0000, proof.getFirst()[25 * 48 + 4]);
        assertEquals(-1, proof.getFirst()[4 * 48 + 4]);
        PpmlPdfInput.source(fixture("plain"), 72).emit(page ->
                assertArrayEquals(proof.removeFirst(), RasterPage.render(page, 48, 32)));
        assertTrue(proof.isEmpty());
    }

    @Test void rejectsAmbiguityBeforeWritingAnything() throws IOException {
        for (String change : List.of("version", "DTD", "subject", "plain", "encrypted", "huge", "start",
                "end", "owner", "parent", "order", "partial", "level")) {
            var out = new ByteArrayOutputStream();
            byte[] data = fixture(change);
            assertThrows(IOException.class, () -> PpmlPdfInput.convert(data, out, 72), change);
            assertEquals(0, out.size(), change);
        }
        for (int dpi : List.of(0, 601)) {
            var source = PpmlPdfInput.source(fixture("plain"), dpi);
            assertThrows(IOException.class, () -> source.emit(page -> fail("Unexpected output")));
        }
    }
}
