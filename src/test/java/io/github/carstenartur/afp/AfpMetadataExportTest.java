// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class AfpMetadataExportTest {
    private static InputStream fixture() throws IOException {
        var out = new ByteArrayOutputStream();
        new StructuredField(0xd3a8a8,0,0,HexFormat.of().parseHex("c4d6c3e4d4c5d5e30000")).write(out);
        new StructuredField(0xd3a8ad,0,0,HexFormat.of().parseHex("c7d9d6e4d7f0f0f1")).write(out);
        new StructuredField(0xd3eeee,0,0,"SECRET".getBytes(StandardCharsets.UTF_8)).write(out);
        new StructuredField(0xd3eeee,0,0,"Xa==1+2;a=Ü,\"Hi\"\n😀".getBytes(StandardCharsets.UTF_8)).write(out);
        out.write(AfpScannerTest.stream(0xd3a9ad,0xd3a9a8));
        return new ByteArrayInputStream(out.toByteArray());
    }
    private static List<NopDecoder> profiles() throws IOException {
        String config="name=Demo\nformat=pairs\nsignature=X";
        return List.of(NopProfile.load(new ByteArrayInputStream(config.getBytes(StandardCharsets.UTF_8))).decoder());
    }
    @Test void escapedMetadataLimitedAndConfidential() throws IOException {
        assertEquals("[]",AfpMetadataExport.json(fixture(),StandardCharsets.UTF_8,List.of(),2));
        String json=AfpMetadataExport.json(fixture(),StandardCharsets.UTF_8,profiles(),8192);
        assertFalse(json.contains("SECRET"));
        assertTrue(json.contains("\"value\":\"=1+2\""));
        assertTrue(json.contains("Ü,\\\"Hi\\\"\\u000a\\ud83d\\ude00"));
        assertTrue(json.contains("\"groups\":[1]"));
        assertThrows(IOException.class,()->AfpMetadataExport.json(fixture(),StandardCharsets.UTF_8,profiles(),json.length()-1));
        assertEquals(json,AfpMetadataExport.json(fixture(),StandardCharsets.UTF_8,profiles(),json.length()));
    }
    @Test void spreadsheetCsvRetainsEscapedMultilineCells() throws IOException {
        var csv=new StringWriter();
        AfpMetadataExport.write(fixture(),StandardCharsets.UTF_8,profiles(),AfpScanner.Mode.STRICT,
                AfpMetadataExport.Format.CSV,csv,d->fail(d.message()));
        assertTrue(csv.toString().startsWith("source,name,value,profile,offset"));
        assertTrue(csv.toString().contains("\"'=1+2\""));
        assertTrue(csv.toString().contains("\"Ü,\"\"Hi\"\"\n😀\""));
        assertFalse(csv.toString().contains("SECRET"));
    }
}
