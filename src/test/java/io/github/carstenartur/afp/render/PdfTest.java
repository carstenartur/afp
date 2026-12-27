package io.github.carstenartur.afp.render;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.document.pdf.PdfDocument;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

class PdfTest {
    private static PageModel page() {
        var mark =
                new PageModel.Path(
                        List.of(
                                new PageModel.Move(0, 0),
                                new PageModel.Quad(3, 6, 6, 0),
                                new PageModel.Close()),
                        0xff336699,
                        null,
                        1);
        return new PageModel(
                200,
                100,
                List.of(
                        PageModel.position(mark, Transform.IDENTITY),
                        PageModel.position(mark, new Transform(1, 0, 0, 1, 10, 20))));
    }

    @Test
    void streamsPagesAndReusesFormAcrossPlacements() throws IOException {
        var out = new ByteArrayOutputStream();
        var doc = new PdfDocument(out, null);
        var sink = PageRenderer.to(doc);
        var p = page();
        sink.render(p);
        assertTrue(out.toString(StandardCharsets.US_ASCII).contains("/Type /Page "));
        sink.render(p);
        doc.finish();
        var pdf = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(pdf.contains("/Count 2"));
        assertTrue(pdf.contains("2 4 4 4 6 0 c"));
        assertEquals(1, pdf.split("/Subtype /Form", -1).length - 1);
        assertEquals(4, pdf.split(" Do\\n", -1).length - 1);
        int start = Integer.parseInt(pdf.split("startxref\\n")[1].split("\\n")[0]);
        assertTrue(pdf.startsWith("xref", start));
        String[] xref = pdf.substring(start).split("\\n");
        int count = Integer.parseInt(xref[1].split(" ")[1]);
        for (int i = 1; i < count; i++)
            assertTrue(
                    pdf.startsWith(i + " 0 obj", Integer.parseInt(xref[i + 2].substring(0, 10))));
        assertThrows(IllegalStateException.class, doc::finish);
        assertThrows(IllegalStateException.class, () -> sink.render(p));
    }

    @Test
    void refusesMissingFontInvalidProfileEmptyAndPartialDocuments() throws IOException {
        var out = new ByteArrayOutputStream();
        assertThrows(
                IllegalArgumentException.class,
                () -> new PdfDocument(out, null, new byte[256], new byte[16], 2000));
        assertEquals(0, out.size());
        var doc = new PdfDocument(out, null);
        assertThrows(IllegalStateException.class, doc::finish);
        var text = new PageModel.Text(0, 5, "test", "mono", 10, -1);
        assertThrows(
                IOException.class,
                () -> PageRenderer.to(doc).render(new PageModel(50, 50, List.of(text))));
        assertThrows(IllegalStateException.class, doc::finish);
        var tiny = new PdfDocument(new ByteArrayOutputStream(), null, null, null, 32);
        assertThrows(IllegalArgumentException.class, () -> PageRenderer.to(tiny).render(page()));
        assertThrows(IllegalStateException.class, tiny::finish);
    }

    @Test
    void passesThroughJpegOnceAndRejectsMismatchedDimensions() throws IOException {
        var encoded = new ByteArrayOutputStream();
        var image = new java.awt.image.BufferedImage(7, 9, java.awt.image.BufferedImage.TYPE_INT_RGB);
        assertTrue(javax.imageio.ImageIO.write(image, "jpeg", encoded));
        byte[] bytes = encoded.toByteArray();
        var photo = new PageModel.Jpeg(7, 9, bytes);
        var out = new ByteArrayOutputStream();
        var pdf = new PdfDocument(out, null);
        var sink = PageRenderer.to(pdf);
        for (int i = 0; i < 2; i++) sink.render(new PageModel(10, 10, List.of(photo)));
        pdf.finish();
        var body = out.toString(StandardCharsets.ISO_8859_1);
        String raw = new String(bytes, StandardCharsets.ISO_8859_1);
        assertTrue(body.contains(raw));
        assertEquals(body.indexOf(raw), body.lastIndexOf(raw));
        var invalid = new PageModel.Jpeg(8, 9, bytes);
        var other = PageRenderer.to(new PdfDocument(new ByteArrayOutputStream(), null));
        assertThrows(IOException.class, () -> other.render(new PageModel(10, 10, List.of(invalid))));
    }
}
