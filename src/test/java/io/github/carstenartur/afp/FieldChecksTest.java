// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class FieldChecksTest {
    private static final int PGD = 0xd3a6af, TLE = 0xd3a090, IEL = 0xd3b2a7;
    private static final int MCF = 0xd3ab8a, MDR = 0xd3abc3, PTX = 0xd3ee9b;
    private static final int MPG = 0xd3abaf, IPG = 0xd3afaf;
    private static final String NAME = "c1c2c3c4c5c6c7c8";
    private static final String PG = "00000bb80bb80009f6000ce4000000";
    private static final String MAPPING = "0012 0c028e00" + NAME + " 04240502";
    private static final List<Integer> PAGE = List.of(0xd3a8a8, 0xd3a8af, 0xd3a8c9);
    private final FieldChecks checks = new FieldChecks();

    private static byte[] bytes(String data) {
        return HexFormat.of().parseHex(data.replace(" ", ""));
    }

    private List<String> codes(int id, String data) {
        return codes(id, data, id == IPG ? PAGE.subList(0, 2) : PAGE);
    }

    private List<String> codes(int id, String data, List<Integer> path) {
        var scope = new AfpScanner.Scope(1, List.of(), path.contains(0xd3a8af) ? 1 : 0, 0, path);
        var result = new ArrayList<String>();
        checks.accept(id, bytes(data), scope, (code, offset, actual, expected, message, hint, reference) -> {
            assertTrue(reference.startsWith("AFPC-0004-10, p. "));
            assertFalse(hint.isBlank());
            result.add(code);
        });
        return result;
    }

    @Test void locationsAndExactRangesReachPublicApi() throws IOException {
        var afp = new ByteArrayOutputStream();
        for (int id : PAGE) new StructuredField(id, 0, 0, bytes(NAME)).write(afp);
        new StructuredField(PGD, 0, 0, bytes("000000000bb80009f6000ce4000000")).write(afp);
        for (int id : List.of(0xd3a9c9, 0xd3a9af, 0xd3a9a8))
            new StructuredField(id, 0, 0, bytes(NAME)).write(afp);
        var report = AfpValidator.validate(new ByteArrayInputStream(afp.toByteArray()));
        var issue = report.issues().stream().filter(i -> i.code().equals("AFP-PGD-003")).findFirst().orElseThrow();
        assertEquals(51, issue.offset());
        assertEquals(62, issue.byteOffset());
        assertEquals("0", issue.actual());
        assertEquals("1..32767", issue.expected());
        assertTrue(issue.reference().contains("310"));
        assertTrue(issue.message().contains("XpgUnits"));
        assertFalse(report.valid());
    }

    @Test void pageDescriptorAndPositionCrossReference() {
        assertTrue(codes(PGD, PG).isEmpty());
        assertEquals(List.of("AFP-PGD-001"), codes(PGD, ""));
        assertTrue(codes(PGD, "0001 0000 8000 000000 008000 000001").containsAll(
                List.of("AFP-PGD-007", "AFP-PGD-003", "AFP-PGD-004", "AFP-PGD-005", "AFP-PGD-006", "AFP-RES-001")));
        assertTrue(codes(0xd3a66b, "034301 084b00000bb80bb8 094c020009f6000ce4").isEmpty());
        String group = "17 000000 000000 0000 2d00 00 000000 000000 0000 2d00 01";
        assertTrue(codes(0xd3ac6b, "01" + group).isEmpty());
        assertEquals(List.of("AFP-OBP-004"), codes(0xd3ac6b, "02" + group));
        assertEquals(List.of("AFP-W-OBP-009"), codes(0xd3ac6b, "01" + group.substring(0, group.length() - 2) + "05"));
    }

    @Test void metadataTripletsAreBoundedAndKeepUnassignedValues() {
        String tag = "05020b00c1 04360000";
        assertTrue(codes(TLE, tag).isEmpty());
        assertTrue(codes(TLE, tag + tag).contains("AFP-TRP-005"));
        assertTrue(codes(TLE, tag + " 05028700d7").contains("AFP-FQN-002"));
        assertTrue(codes(TLE, tag + " 0a808000000000000000").contains("AFP-TLE-001"));
        assertEquals(List.of("AFP-TRP-001"), codes(TLE, "ff02"));
        assertEquals(List.of("AFP-TRP-001"), codes(TLE, "0000"));
        assertTrue(codes(TLE, "030201").contains("AFP-TRP-004"));
        assertTrue(codes(IEL, "0502ca00c1 062dffffffff").isEmpty());
        assertTrue(codes(IEL, "0502ca00c1 0a2dffffffff00000001").isEmpty());
        assertTrue(codes(IEL, "0502ca00c1").contains("AFP-TRP-006"));
        assertTrue(codes(IEL, "0502ca00c1 052d000000").contains("AFP-TRP-004"));
        assertTrue(codes(IEL, "0502ca00c1 062dffffffff 05020d00d7 05028700d7").contains("AFP-TRP-005"));
    }

    @Test void fontScopeAndSplitControls() {
        assertTrue(codes(MCF, MAPPING).isEmpty());
        assertTrue(codes(MCF, MAPPING).contains("AFP-FONT-001"));
        assertTrue(codes(MCF, "0007 05028500c1").contains("AFP-MCF-002"));
        assertTrue(codes(MDR, "000e 0c02de00" + NAME).contains("AFP-TRP-006"));
        assertTrue(codes(PTX, "2bd303f1").isEmpty());
        assertTrue(codes(PTX, "02 07da2bd303f003").isEmpty()); // apparent SCFL inside transparent data
        assertTrue(codes(PTX, "2bd303f003").contains("AFP-W-FONT-002"));
        codes(0xd3a8af, NAME);
        codes(0xd3a89b, NAME);
        assertTrue(codes(PTX, "2bd303f002").contains("AFP-W-FONT-002"));
    }

    @Test void mappingWarningsCannotHideAFramingError() {
        String group = "001f 0502de00c1 18100041" + "00".repeat(20);
        var issues = codes(MDR, group.repeat(8) + "0000");
        assertEquals(8, issues.stream().filter("AFP-W-MDR-002"::equals).count());
        assertTrue(issues.contains("AFP-MAP-001"));
    }

    @Test void contiguousDoubleByteSectionsShareOneLocalId() {
        String group = "0013 05028500c1 05028600c2 04240502 0325";
        assertTrue(codes(MCF, group + "41" + group + "42").isEmpty());
        assertTrue(codes(MCF, group + "41" + group + "41").contains("AFP-MCF-003"));
    }

    @Test void documentAndGroupPageInclusionsNeedNoMapping() {
        String ipg = NAME + " 0000000000000000 80 05028300c1";
        for (var path : List.of(List.of(0xd3a8a8), List.of(0xd3a8a8, 0xd3a8ad))) {
            assertTrue(codes(IPG, ipg, path).isEmpty());
            assertTrue(codes(IPG, ipg, path).isEmpty());
            assertTrue(codes(IPG, ipg + " 035aaf", path).contains("AFP-TRP-004"));
            assertTrue(codes(IPG, NAME + " 0000000000000000 80", path).contains("AFP-TRP-006"));
        }
    }

    @Test void containerClassDependsOnDirectParent() {
        int boc = 0xd3a892;
        String metadata = "18100050" + "00".repeat(20);
        String presentation = "18100001" + "00".repeat(20);
        for (var path : List.of(List.of(0xd3a8a8, boc), List.of(0xd3a8a8, 0xd3a8ad, boc))) {
            assertEquals(List.of("AFP-TRP-006"), codes(boc, NAME, path));
            assertTrue(codes(boc, NAME + metadata, path).isEmpty());
            assertEquals(List.of("AFP-BOC-001"), codes(boc, NAME + presentation, path));
            assertEquals(List.of("AFP-TRP-005"), codes(boc, NAME + metadata + metadata, path));
        }
        assertTrue(codes(boc, NAME + presentation, List.of(0xd3a8a8, 0xd3a8af, boc)).isEmpty());
    }

    @Test void resourceObjectTypeAndContainerClassification() {
        int brs = 0xd3a8ce;
        String header = NAME + "0000";
        String container = "0a2192" + "00".repeat(7);
        String overlay = "0a21fc" + "00".repeat(7);
        var path = List.of(0xd3a8c6, brs);
        assertEquals(List.of("AFP-TRP-006"), codes(brs, header, path));
        assertEquals(List.of("AFP-TRP-006"), codes(brs, header + container, path));
        assertTrue(codes(brs, header + container + "18100041" + "00".repeat(20), path).isEmpty());
        assertTrue(codes(brs, header + overlay, path).isEmpty());
        assertEquals(List.of("AFP-TRP-005"), codes(brs, header + overlay + overlay, path));
        assertEquals(List.of("AFP-TRP-004"), codes(brs, header + "0321fc", path));
        assertEquals(List.of("AFP-RES-001"), codes(brs, header + "0a21fc" + "00".repeat(6) + "01", path));
        assertEquals(List.of("AFP-BRS-001"), codes(brs, header + "0a2100" + "00".repeat(7), path));
    }

    @Test void includedPageNeedsMappingAndCanHaveExtendedName() {
        String ipg = NAME + " 0000000000000000 80 05028300c1";
        assertTrue(codes(IPG, ipg).contains("AFP-IPG-004"));
        codes(0xd3a8af, NAME);
        assertTrue(codes(MPG, "0013 05028300c1 0c028700" + NAME).isEmpty());
        assertTrue(codes(IPG, ipg).isEmpty());
        assertTrue(codes(IPG, ipg + " 085aaf0000000001".repeat(2)).contains("AFP-TRP-005"));
        assertTrue(codes(IPG, ipg + " 05020100c2").contains("AFP-W-IPG-005"));
        assertTrue(codes(IPG, ipg + " 035aaf").contains("AFP-TRP-004"));
    }
}
