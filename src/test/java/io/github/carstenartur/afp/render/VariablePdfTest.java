// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.render;

import static io.github.carstenartur.afp.render.PressPdfTest.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.AfpGroups;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpPrintRecords;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.NopDecoder;
import io.github.carstenartur.afp.StructuredField;
import io.github.carstenartur.document.desktop.CmykPress;
import io.github.carstenartur.document.pdf.PdfRecord;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VariablePdfTest {
    private static String object(String body, String id) {
        String marker = "\n" + id + " 0 obj\n";
        int pos = body.indexOf(marker);
        assertTrue(pos > 0);
        return body.substring(pos + marker.length(), body.indexOf("\nendobj", pos));
    }

    private static String capture(String text, String regex) {
        var matcher = Pattern.compile(regex).matcher(text);
        assertTrue(matcher.find(), regex);
        return matcher.group(1);
    }

    @Test
    void linksDocumentsRecordsAndPagesInBothDirections() throws Exception {
        var out = new ByteArrayOutputStream();
        var groups = List.of(
                new AfpGroups.Group(1, 1, 1, 2, Map.of("TLE:A", "Anne", "NOP:X", "Internal")),
                new AfpGroups.Group(1, 2, 3, 3, Map.of("TLE:A", "Bob")),
                new AfpGroups.Group(2, 3, 4, 4, Map.of("TLE:A", "李")));
        assertTrue(AfpPrintRecords.from(groups).getFirst().metadata().isEmpty());
        var records = AfpPrintRecords.from(groups, Map.of("TLE:A", "TEST_Name"));
        assertFalse(records.getFirst().toString().contains("Anne"));
        var writer = new CmykPress(testProfile()).vt1(out, null, SETTINGS, 1 << 20, records);
        for (int i = 0; i < 4; i++) writer.accept(page(c -> {}));
        writer.finish();
        var s = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(s.contains("pdfxid:GTS_PDFXVersion=\"PDF/X-4\""));
        assertTrue(s.contains("pdfvtid:GTS_PDFVTVersion=\"PDF/VT-1\""));
        assertEquals(capture(s, "xmp:ModifyDate=\"([^\"]+)\""),
                capture(s, "pdfvtid:GTS_PDFVTModDate=\"([^\"]+)\""));
        String rootId = capture(object(s, "1"), "/DPartRoot ([0-9]+) 0 R");
        String root = object(s, rootId);
        assertTrue(root.contains("/RecordLevel 2"));
        assertTrue(root.contains("/NodeNameList [/Job /Document /Recipient]"));
        String jobId = capture(root, "/DPartRootNode ([0-9]+) 0 R");
        String job = object(s, jobId);
        assertTrue(job.contains("/Parent " + rootId + " 0 R"));
        String[] documents = capture(job, "/DParts \\[\\[([^\\]]+)").trim().split(" 0 R *");
        assertEquals(2, documents.length);
        String[] pages = capture(object(s, "2"), "/Kids \\[([^\\]]+)").trim().split(" 0 R *");
        assertEquals(4, pages.length);
        for (int i = 0; i < pages.length; i++) {
            String id = capture(object(s, pages[i]), "/DPart ([0-9]+) 0 R");
            String leaf = object(s, id);
            String documentId = documents[i < 3 ? 0 : 1];
            assertTrue(object(s, documentId).contains("/Parent " + jobId + " 0 R"));
            assertTrue(object(s, documentId).contains(id + " 0 R"));
            assertTrue(leaf.contains("/Parent " + documentId + " 0 R"));
            assertTrue(leaf.contains("/Start " + pages[i < 2 ? 0 : i] + " 0 R"));
            if (i < 2) assertTrue(leaf.contains("/End " + pages[1] + " 0 R"));
            else assertFalse(leaf.contains("/End "));
            assertTrue(leaf.contains("/DPM << /TEST_Name <FEFF"));
        }
        assertTrue(s.contains("<FEFF674E>"));
        assertFalse(s.contains("0049006E007400650072006E0061006C"));
    }

    @Test
    void exportsOnlySelectedGroupFieldsWithAfpReader(@TempDir Path temp) throws Exception {
        var path = temp.resolve("record.afp");
        try (var stream = Files.newOutputStream(path)) {
            for (int id : new int[]{0xd3a8a8, 0xd3a8ad, 0xd3a090, 0xd3eeee, 0xd3a8af, 0xd3a8c9,
                                    0xd3a6af, 0xd3a9c9, 0xd3a9af, 0xd3a9ad, 0xd3a9a8}) {
                String hex = switch (id) {
                    case 0xd3a090 -> "05020b00c105360000c2";
                    case 0xd3eeee -> "2a";
                    case 0xd3a6af -> "00000bb80bb80009f6000ce4000000";
                    default -> "";
                };
                new StructuredField(id, 0, 0, HexFormat.of().parseHex(hex)).write(stream);
            }
        }
        NopDecoder decoder = entry -> List.of(new NopDecoder.Value("local", "zip", "1234"));
        var selection = new AfpGroups.Selection(Charset.forName("IBM500"),
                Set.of("TLE:A", "NOP:zip"), List.of(decoder));
        var out = new ByteArrayOutputStream();
        var usage = AfpPrintRecords.write(path, new AfpPageReader(), AfpResourceLibrary.EMPTY,
                selection, Map.of("TLE:A", "TEST_Order", "NOP:zip", "TEST_Zip"),
                new CmykPress(testProfile()), SETTINGS, out, null, 1 << 20);
        assertEquals(1, usage.pages());
        String body = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(body.contains("/TEST_Order <FEFF0042>"));
        assertTrue(body.contains("/TEST_Zip <FEFF0031003200330034>"));
        assertFalse(body.contains("NOP:zip"));
    }

    @Test
    void rejectsGapsOverlapsMissingExtraAndInvalidMetadata() throws Exception {
        var press = new CmykPress(testProfile());
        var out = new ByteArrayOutputStream();
        var first = new PdfRecord(1, 1, 1, Map.of());
        assertThrows(IllegalArgumentException.class,
                () -> press.vt1(out, null, SETTINGS, 1 << 20, List.of(first, first)));
        assertThrows(IllegalArgumentException.class, () -> press.vt1(out, null, SETTINGS, 1 << 20,
                List.of(first, new PdfRecord(1, 3, 4, Map.of()))));
        assertThrows(IllegalArgumentException.class,
                () -> new PdfRecord(1, 1, 1, Map.of("BadKey /Inject", "value")));
        assertThrows(IllegalArgumentException.class,
                () -> new PdfRecord(1, 1, 1, Map.of("TEST_Bad", "\u0000")));
        var group = new AfpGroups.Group(1, 1, 1, 1, Map.of());
        assertThrows(IllegalArgumentException.class,
                () -> AfpPrintRecords.from(List.of(group), Map.of("TLE:missing", "TEST_Code")));
        assertEquals(0, out.size());
        var tooShort = press.vt1(out, null, SETTINGS, 1 << 20, List.of(new PdfRecord(1, 1, 2, Map.of())));
        tooShort.accept(page(c -> {}));
        assertThrows(IOException.class, tooShort::finish);
        var tooLong = press.vt1(out, null, SETTINGS, 1 << 20, List.of(first));
        tooLong.accept(page(c -> {}));
        assertThrows(IOException.class, () -> tooLong.accept(page(c -> {})));
        assertThrows(IllegalStateException.class, tooLong::finish);
    }
}
