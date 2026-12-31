package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import io.github.carstenartur.afp.render.Java2DRenderer;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.analysis.JobAnalyzer;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Read the painted output, not the encoder's matrix or the AFP data bytes. */
class BarcodeReadbackTest {
    private static final String NAME = "c1c2c3c4c5c6c7c8";
    private static final String TEXT = "4146502d31323334";

    private static void write(ByteArrayOutputStream out, int id, String body) throws IOException {
        new StructuredField(id, 0, 0, HexFormat.of().parseHex(body)).write(out);
    }

    private static byte[] input(String kind, String data, int orientation) throws IOException {
        var out = new ByteArrayOutputStream();
        write(out, 0xd3a8a8, NAME);
        write(out, 0xd3a8af, NAME);
        write(out, 0xd3a8c9, NAME);
        write(out, 0xd3a6af, "000002d002d0000190000190000000");
        write(out, 0xd3a9c9, NAME);
        write(out, 0xd3a8eb, NAME);
        write(out, 0xd3a8c7, NAME);
        write(out, 0xd3a66b, "034301084b000002d002d0094c0200012c000078");
        String origin = List.of("00001e00001e", "00017200001e", "000172000172", "00001e000172").get(orientation);
        String axes = List.of("00002d00", "2d005a00", "5a008700", "87000000").get(orientation);
        write(out, 0xd3ac6b, "0117"+origin+axes+"0000000000000000002d0001");
        write(out, 0xd3abeb, "0005030400");
        String module = kind.equals("1c00") ? "19" : "10";
        write(out, 0xd3a6eb, "000002d002d0ffffffff0000"+kind+"ff0000"+module+"ffff010000");
        write(out, 0xd3a9c7, NAME);
        write(out, 0xd3eeeb, "80000c000c"+data);
        write(out, 0xd3a9eb, NAME);
        write(out, 0xd3a9af, NAME);
        write(out, 0xd3a9a8, NAME);
        return out.toByteArray();
    }

    private static PageModel page(byte[] afp) throws IOException {
        var pages = new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(afp), pages::add);
        new PreviewReader(" ".repeat(256), 10, 6).read(new ByteArrayInputStream(afp), pages::add);
        assertEquals(2, pages.size());
        assertEquals(pages.getFirst(), pages.getLast());
        return pages.getFirst();
    }

    private static Result read(PageModel page, BarcodeFormat format) throws NotFoundException {
        boolean matrix = format == BarcodeFormat.DATA_MATRIX;
        int n = matrix ? 600 : 1200;
        var image = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, n, n);
            int scale = matrix ? 5 : 3;
            graphics.scale(scale, scale);
            new Java2DRenderer(graphics).render(page);
        } finally {
            graphics.dispose();
        }
        var luminance = new RGBLuminanceSource(n, n, image.getRGB(0, 0, n, n, null, 0, n));
        return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(luminance)),
                Map.of(DecodeHintType.POSSIBLE_FORMATS, List.of(format), matrix ? DecodeHintType.PURE_BARCODE : DecodeHintType.TRY_HARDER, true));
    }

    @Test void dataMatrixHandlesTextRectanglesAndSeparateRegions() throws Exception {
        for (String size : List.of("00120012", "00000000", "00200020", "00240010")) {
            var page = page(input("1c00", "00"+size+"0000000000"+TEXT, 0));
            assertEquals("AFP-1234", read(page, BarcodeFormat.DATA_MATRIX).getText(), size);
        }
    }

    @Test void qrPreservesTextAndObjectAreaOrientation() throws Exception {
        for (int turn=0; turn<4; turn++) {
            var page = page(input("2002", "000002020000000000"+TEXT, turn));
            var result = read(page, BarcodeFormat.QR_CODE);
            assertEquals("AFP-1234", result.getText());
            var finder = result.getResultPoints()[1];
            assertEquals(turn == 1 || turn == 2, finder.getX() > 600);
            assertEquals(turn >= 2, finder.getY() > 600);
        }
    }

    @Test void code128UsesCodePage1303() throws Exception {
        var page = page(input("1102", "c1c6d760f1f2f3f4", 0));
        assertEquals("AFP-1234", read(page, BarcodeFormat.CODE_128).getText());
    }

    @Test void pdf417UsesExplicitColumnsAndSecurityLevel() throws Exception {
        for (String rows : List.of("ff", "0a")) {
            var page = page(input("1e00", "0004"+rows+"020000"+TEXT, 0));
            var result = read(page, BarcodeFormat.PDF_417);
            assertEquals("AFP-1234", result.getText());
            assertEquals("2", result.getResultMetadata().get(ResultMetadataType.ERROR_CORRECTION_LEVEL));
            assertTrue(result.getResultPoints()[0].getY() < result.getResultPoints()[1].getY());
        }
    }

    @Test void readbackCliChecksRecipientValuesWithoutPrintingThem(@TempDir Path temp) throws Exception {
        var job = temp.resolve("sample.afp");
        var expected = temp.resolve("checks.tsv");
        var out = new ByteArrayOutputStream();
        String[] args = {"afp", job.toString(), "--expect", expected.toString()};
        for (String[] sample : new String[][] {
                {"2002", "000002020000000000"+TEXT, "QR_CODE"},
                {"1c00", "00001200120000000000"+TEXT, "DATA_MATRIX"},
                {"1102", "c1c6d760f1f2f3f4", "CODE_128"},
                {"1e00", "0004ff020000"+TEXT, "PDF_417"}}) {
            Files.write(job, input(sample[0], sample[1], 0));
            Files.writeString(expected, "1\t1\t" + sample[2] + "\tAFP-1234\n");
            out.reset();
            assertEquals(0, BarcodeTool.run(args, out), sample[2]);
            String csv = out.toString(StandardCharsets.UTF_8);
            assertTrue(csv.contains("1,1,1," + sample[2] + ","));
            assertTrue(csv.endsWith(",true,0,0,MATCH,PASS\n"));
            assertFalse(csv.contains("AFP-1234"));
        }
        Files.writeString(expected, "1\t1\tPDF_417\tOther recipient\n");
        out.reset();
        assertEquals(1, BarcodeTool.run(args, out));
        assertTrue(out.toString(StandardCharsets.UTF_8).endsWith(",MISMATCH,FAIL\n"));
        assertFalse(out.toString(StandardCharsets.UTF_8).contains("Other recipient"));
        out.reset();
        assertEquals(1, BarcodeTool.run(new String[]{"afp", job.toString(), "--quiet-px", "180"}, out));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains(",false,0,0,UNCHECKED,FAIL"));
    }

    @Test void barcodeStudyUsesDisjointWindowsAcrossStripsAndFindsRepeatedValues() throws Exception {
        var regions = List.of(new BarcodeStudy.Region(120, 120, 500, 500), new BarcodeStudy.Region(0, 0, 80, 80));
        var study = new BarcodeStudy(regions);
        var bytes = input("2002", "000002020000000000"+TEXT, 0);
        JobAnalyzer.scan(sink -> {
            for (int i = 0; i < 2; i++)
                new AfpPrintInput().source(new ByteArrayInputStream(bytes), 0, 0).emit(sink);
        }, DocumentJob.Limits.DEFAULT, 0, 0, 300, new PrintRaster.Session(), study);
        var checks = study.results();
        assertEquals(4, checks.size());
        assertEquals(BarcodeFormat.QR_CODE, checks.get(0).format());
        assertEquals(0, checks.get(0).duplicatePage());
        assertNull(checks.get(1).format());
        assertEquals(1, checks.get(2).duplicatePage());
        assertEquals(1, checks.get(2).duplicateRegion());
        assertThrows(IllegalArgumentException.class, () -> new BarcodeStudy(List.of(regions.get(0), regions.get(0))));
        assertThrows(IllegalArgumentException.class, () -> new BarcodeStudy(regions).beginSide(619, 619));
        assertThrows(IllegalArgumentException.class, () -> new BarcodeStudy(List.of()).beginSide(4096, 4096));
    }

    @Test void rejectUnsupportedOptionsBeforePainting() {
        for (String data : List.of("00", "000029030000000000", "000002040000000000",
                "000002020100000000", "0000020200000000005c"))
            assertThrows(IOException.class, () -> page(input("2002", data+TEXT, 0)));
        assertThrows(IOException.class, () -> page(input("1102", "8ff1", 0)));
        assertThrows(IOException.class, () -> page(input("1e00", "001e5a040000"+TEXT, 0)));
        assertThrows(IOException.class, () -> page(input("1e00", "0004ff040001"+TEXT, 0)));
    }
}
