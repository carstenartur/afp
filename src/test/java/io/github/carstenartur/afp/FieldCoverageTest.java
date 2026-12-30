package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.internal.ModcaParser;
import java.io.*;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class FieldCoverageTest {
    @Test void table53IdentifiersHaveExplicitTokens() {
        int[] ids = {
            0xd3a088, 0xd3a090, 0xd3a288, 0xd3a66b, 0xd3a67b, 0xd3a688, 0xd3a692, 0xd3a69b, 0xd3a6af, 0xd3a6bb,
            0xd3a6c5, 0xd3a6eb, 0xd3a6fb, 0xd3a77b, 0xd3a788, 0xd3a79b, 0xd3a7a8, 0xd3a7af, 0xd3a85f, 0xd3a87b,
            0xd3a892, 0xd3a89b, 0xd3a8a5, 0xd3a8a7, 0xd3a8a8, 0xd3a8ad, 0xd3a8af, 0xd3a8bb, 0xd3a8c4, 0xd3a8c5,
            0xd3a8c6, 0xd3a8c7, 0xd3a8c9, 0xd3a8cc, 0xd3a8cd, 0xd3a8ce, 0xd3a8d9, 0xd3a8df, 0xd3a8eb, 0xd3a8fb,
            0xd3a95f, 0xd3a97b, 0xd3a992, 0xd3a99b, 0xd3a9a5, 0xd3a9a7, 0xd3a9a8, 0xd3a9ad, 0xd3a9af, 0xd3a9bb,
            0xd3a9c4, 0xd3a9c5, 0xd3a9c6, 0xd3a9c7, 0xd3a9c9, 0xd3a9cc, 0xd3a9cd, 0xd3a9ce, 0xd3a9d9, 0xd3a9df,
            0xd3a9eb, 0xd3a9fb, 0xd3ab88, 0xd3ab8a, 0xd3ab92, 0xd3ab9b, 0xd3abaf, 0xd3abbb, 0xd3abc3, 0xd3abcc,
            0xd3abcd, 0xd3abd8, 0xd3abea, 0xd3abeb, 0xd3abfb, 0xd3ac6b, 0xd3ac7b, 0xd3acaf, 0xd3adc3, 0xd3af5f,
            0xd3afaf, 0xd3afc3, 0xd3afd8, 0xd3b15f, 0xd3b18a, 0xd3b19b, 0xd3b1af, 0xd3b1df, 0xd3b288, 0xd3b2a7,
            0xd3b490, 0xd3ee7b, 0xd3ee92, 0xd3ee9b, 0xd3eebb, 0xd3eeeb, 0xd3eeee, 0xd3eefb};
        assertEquals(98,ids.length);
        for (int id : ids) assertNotEquals(ModcaParser.OTHER,AfpParser.token(id),Integer.toHexString(id));
    }

    @Test void newlyNamedFieldsKeepOldExtensionPoints() throws IOException {
        int[] ids = {
            0xd3a088, 0xd3a090, 0xd3a67b, 0xd3a692, 0xd3a69b, 0xd3a77b, 0xd3a79b, 0xd3a7a8,
            0xd3a7af, 0xd3a87b, 0xd3a8a5, 0xd3a8a7, 0xd3a8d9, 0xd3a97b, 0xd3a9a5, 0xd3a9a7,
            0xd3a9d9, 0xd3ab88, 0xd3ab92, 0xd3ab9b, 0xd3abaf, 0xd3abcd, 0xd3abea, 0xd3ac7b,
            0xd3adc3, 0xd3afaf, 0xd3b18a, 0xd3b1df, 0xd3b288, 0xd3b2a7, 0xd3b490, 0xd3ee7b};
        assertEquals(32,ids.length);
        for (int id : ids) {
            for (byte[] input : new byte[][]{
                    AfpScannerTest.stream(0xd3a8a8,id,0xd3a9a8),
                    AfpScannerTest.stream(0xd3a8a8,0xd3a8ad,id,0xd3a9ad,0xd3a9a8),
                    AfpScannerTest.stream(0xd3a8a8,0xd3a8af,id,0xd3a9af,0xd3a9a8),
                    AfpScannerTest.stream(0xd3a8a8,0xd3a8af,0xd3a8c9,id,0xd3a9c9,0xd3a9af,0xd3a9a8)}) {
                var fields = new ArrayList<Integer>();
                new AfpParser().parse(new ByteArrayInputStream(input),new AfpListener() {
                    @Override public void field(StructuredField f) { fields.add(f.identifier()); }
                });
                assertTrue(fields.contains(id));
                assertEquals(input.length/9,fields.size());
            }
        }
    }

    @Test void indexedPrintFileAndWrappedDocument() throws IOException {
        var out = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a5,0xd3eeee,0xd3a8a7,0xd3b2a7,0xd3a090,0xd3a9a7,
                0xd3a8a8,0xd3a8ad,0xd3a090,0xd3a9ad,0xd3a9a8,0xd3a9a5}) {
            String data = switch (id) {
                case 0xd3a8a8 -> "c4d6c3e4d4c5d5e30000";
                case 0xd3a8ad -> "c7d9d6e4d7f0f0f1";
                case 0xd3b2a7 -> "0502ca00c1062dffffffff";
                case 0xd3a090 -> "05020b00c205360000c3";
                default -> "";
            };
            new StructuredField(id, 0, 0, java.util.HexFormat.of().parseHex(data)).write(out);
        }
        var bytes = out.toByteArray();
        var entries=new ArrayList<AfpScanner.Entry>();
        AfpScanner.scan(new ByteArrayInputStream(bytes),AfpScanner.Mode.STRICT,entries::add,d->fail(d.message()));
        assertEquals(1,entries.get(3).scope().index());
        assertEquals(0,entries.get(8).scope().index());
        assertEquals(1,entries.get(8).scope().groups().size());
    }
}
