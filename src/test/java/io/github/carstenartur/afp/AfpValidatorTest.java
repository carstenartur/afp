// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class AfpValidatorTest {
    private static final String DOCUMENT = "c4d6c3e4d4c5d5e30000";
    private static final String PAGE = "d7c1c7c5f0f0f0f1";
    private static final String ACTIVE = "c1c3e3c9e5c5f0f1";
    private static final String GEOMETRY = "00000bb80bb80009f6000ce4000000";
    private static final String BROKEN = "000000000bb80009f6000ce4000000";
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

    private void field(int id, int flags, String data) throws IOException {
        new StructuredField(id, flags, 0, HexFormat.of().parseHex(data)).write(bytes);
    }
    private void field(int id, String data) throws IOException { field(id, 0, data); }
    private void empty(int... ids) throws IOException {
        for (int id : ids) field(id, "");
    }
    private void startPage() throws IOException {
        field(0xd3a8af, PAGE);
        field(0xd3a8c9, ACTIVE);
    }
    private ByteArrayInputStream input() { return new ByteArrayInputStream(bytes.toByteArray()); }
    private AfpValidator.Report report() throws IOException { return AfpValidator.validate(input()); }
    private static AfpValidator.Issue find(AfpValidator.Report report, String code) {
        return report.issues().stream().filter(i -> code.equals(i.code())).findFirst()
                .orElseThrow(() -> new AssertionError(report.json()));
    }

    @Test void strictPassesOriginalPhysicalFieldsAndAllowsWarnings() throws IOException {
        field(0xd3a8a8, DOCUMENT);
        startPage();
        field(0xd3a6af, GEOMETRY);
        field(0xd3a66b, "034301084b00000bb80bb8094c020009f6000ce4");
        new StructuredField(0xd3eeee, 0, 7, new byte[]{90}).write(bytes);
        empty(0xd3a9c9);
        field(0xd3a9af, PAGE);
        field(0xd3a9a8, "ffff000000000000");
        var result = report();
        assertTrue(result.valid(), result::json);
        assertEquals(9, result.fields());
        assertEquals(1, result.issues().size());
        assertEquals(AfpValidator.Severity.WARNING, find(result, "AFP-W-SFI-004").severity());
        var copy = new ByteArrayOutputStream();
        var warnings = new ArrayList<AfpScanner.Diagnostic>();
        AfpScanner.scan(input(), AfpScanner.Mode.STRICT, e -> e.field().write(copy), warnings::add);
        assertArrayEquals(bytes.toByteArray(), copy.toByteArray());
        assertEquals(1, warnings.size());
    }

    @Test void collectTwoPagesWithPhysicalLocationsAndNoPrivatePayload() throws IOException {
        field(0xd3a8a8, DOCUMENT);
        for (int page = 1; page <= 2; page++) {
            startPage();
            field(0xd3a6af, BROKEN);
            empty(0xd3a9c9, 0xd3a9af);
            if (page == 1) field(0xd3eeee, "2f70726976617465");
        }
        empty(0xd3a9a8);
        var r = report();
        assertTrue(r.complete());
        assertFalse(r.truncated());
        assertFalse(r.valid());
        assertEquals(2, r.issues().size(), r::json);
        var first = find(r, "AFP-PGD-003");
        assertEquals("PGD", first.field());
        assertEquals("D3A6AF", first.id());
        assertEquals("File/BDT/BPG/BAG", first.path());
        assertEquals(53, first.offset());
        assertEquals(64, first.byteOffset());
        assertEquals(4, first.ordinal());
        assertEquals(1, first.document());
        assertEquals(1, first.page());
        assertEquals(2, r.issues().getLast().page());
        assertTrue(first.describe().contains("310"));
        assertTrue(r.json().contains("\"version\":1"));
        assertFalse(r.json().contains("private"));
        assertFalse(r.json().contains("2f707269"));
        var diagnostics = new ArrayList<AfpScanner.Diagnostic>();
        var error = assertThrows(IOException.class, () ->
                AfpScanner.scan(input(), AfpScanner.Mode.STRICT, e -> {}, diagnostics::add));
        assertEquals(List.of(new AfpScanner.Diagnostic(64, 0, first.describe())), diagnostics);
        assertEquals(first.describe(), error.getMessage());
        var limited = AfpValidator.validate(input(), 1);
        assertTrue(limited.truncated());
        assertFalse(limited.complete());
        assertEquals(List.of(first), limited.issues());
        for (int n : new int[]{0, 201})
            assertThrows(IllegalArgumentException.class, () -> AfpValidator.validate(input(), n));
    }

    @Test void preserveOldReaderAndReportMissingPageEnd() throws IOException {
        empty(0xd3a8a8, 0xd3a8af, 0xd3a9af, 0xd3a9a8);
        new AfpParser().parse(input(), new AfpListener() {});
        var entries = new ArrayList<AfpScanner.Entry>();
        AfpScanner.scan(input(), AfpScanner.Mode.COMPATIBLE, entries::add, d -> {});
        assertEquals(4, entries.size());
        find(report(), "AFP-NAME-001");
        find(report(), "AFP-AEG-001");

        bytes.reset();
        field(0xd3a8a8, DOCUMENT);
        startPage();
        field(0xd3a6af, GEOMETRY);
        empty(0xd3a9c9, 0xd3a9a8);
        var pair = find(report(), "AFP-PAIR-001");
        assertEquals("EPG", pair.expected());
        assertEquals("EDT", pair.actual());
        assertEquals(1, pair.page());
        assertEquals(1, pair.document());
        assertTrue(pair.reference().contains("Fig. 27"));
    }

    @Test void grammarFailureStillChecksLaterFramedFields() throws IOException {
        empty(0xd3a9af);
        field(0xd3a8a8, DOCUMENT);
        startPage();
        field(0xd3a6af, BROKEN);
        empty(0xd3a9c9, 0xd3a9af, 0xd3a9a8);
        var r = report();
        assertTrue(r.complete());
        assertEquals("EPG", find(r, "AFP-SYNTAX-001").actual());
        assertTrue(find(r, "AFP-SYNTAX-001").expected().contains("BDT"));
        assertEquals(73, find(r, "AFP-PGD-003").byteOffset());
    }

    @Test void mapSegmentOffsetPastExtensionAndBeforePadding() throws IOException {
        field(0xd3a8a8, DOCUMENT);
        startPage();
        field(0xd3a6af, 0x20, "0000");
        field(0xd3a6af, 0x88, "02ab" + BROKEN.substring(4) + "01");
        empty(0xd3a9c9, 0xd3a9af, 0xd3a9a8);
        var r = report();
        assertEquals(8, r.fields());
        var found = find(r, "AFP-PGD-003");
        assertEquals(5, found.ordinal());
        assertEquals(64, found.offset());
        assertEquals(75, found.byteOffset());
        assertEquals(1, r.issues().size());
    }

    @Test void interruptedSegmentRetainsTheFollowingRecord() throws IOException {
        field(0xd3a8a8, DOCUMENT);
        field(0xd3eeee, 0x20, "5a");
        field(0xd3a9a8, PAGE);
        var r = report();
        assertTrue(r.complete());
        assertEquals(3, r.fields());
        assertEquals("EDT", find(r, "AFP-SEG-001").actual());
        assertEquals(29, find(r, "AFP-NAME-003").offset());
    }

    @Test void invalidFramingNeverScansForMarkersOrHidesIoErrors() throws IOException {
        bytes.write(23);
        field(0xd3a8a8, DOCUMENT);
        var r = report();
        assertFalse(r.complete());
        assertFalse(r.truncated());
        assertEquals(0, r.fields());
        assertEquals("SFI", find(r, "AFP-SFI-001").field());
        bytes.reset();
        empty(0);
        assertEquals("000000", find(report(), "AFP-ID-001").id());
        bytes.reset();
        bytes.writeBytes(HexFormat.of().parseHex("5a000bd3eeee0000005a"));
        assertEquals(10, find(report(), "AFP-SFI-001").byteOffset());
        var problem = new IOException("device unavailable");
        InputStream broken = new InputStream() {
            @Override public int read() throws IOException { throw problem; }
        };
        assertSame(problem, assertThrows(IOException.class, () -> AfpValidator.validate(broken)));
    }

    @Test void diagnoseRequiredFieldsAndDescriptorOrder() throws IOException {
        empty(0xd3a8a7, 0xd3a9a7);
        field(0xd3a8a8, DOCUMENT);
        startPage();
        field(0xd3a6af, GEOMETRY);
        field(0xd3a6af, GEOMETRY);
        empty(0xd3a9c9, 0xd3a89b, 0xd3a99b, 0xd3a8fb, 0xd3a8c7, 0xd3a9c7, 0xd3a9fb);
        empty(0xd3a9af, 0xd3a9a8);
        var r = report();
        for (var code : List.of("AFP-IDX-001", "AFP-AEG-002", "AFP-TEXT-001", "AFP-OEG-001"))
            find(r, code);
    }

    @Test void resourceTypeIsScopedAndOldDocumentTripletIsDistinct() throws IOException {
        field(0xd3a8a8, DOCUMENT + "0821020080000000");
        empty(0xd3a9a8);
        var r = report();
        assertTrue(r.valid(), r::json);
        find(r, "AFP-W-BDT-001");
        bytes.reset();
        empty(0xd3a8c6);
        field(0xd3a8ce, DOCUMENT + "0a21fc00000000000000");
        empty(0xd3eeee);
        field(0xd3a85f, PAGE);
        empty(0xd3a95f, 0xd3a9ce, 0xd3a9c6);
        field(0xd3a8a8, DOCUMENT);
        empty(0xd3a9a8);
        var error = find(report(), "AFP-BRS-002");
        assertEquals("BPS", error.actual());
        assertEquals("BMO", error.expected());
    }

    @Test void inlineMapCannotInheritFromAnotherForm() throws IOException {
        empty(0xd3a8c6);
        field(0xd3a8ce, DOCUMENT + "0a21fe00000000000000");
        empty(0xd3a8cd, 0xd3a8c4, 0xd3b1af, 0xd3a688, 0xd3a9c4);
        field(0xd3a8cc, PAGE);
        empty(0xd3a288, 0xd3a9cc, 0xd3a9cd, 0xd3a9ce, 0xd3a9c6);
        field(0xd3a8a8, DOCUMENT);
        field(0xd3a8cc, PAGE);
        empty(0xd3a288, 0xd3a9cc, 0xd3a9a8);
        var r = report();
        assertEquals(1, r.issues().size(), r::json);
        assertEquals(17, find(r, "AFP-MEDIUM-001").ordinal());
    }

    @Test void boundDeepNestingBeforeParserRecursion() throws IOException {
        field(0xd3a8a8, DOCUMENT);
        for (int i = 0; i < 128; i++) field(0xd3a8ad, PAGE);
        var r = report();
        assertFalse(r.complete());
        find(r, "AFP-LIMIT-001");
    }
}
