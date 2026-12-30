// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class TagDecoderTest {
    private static final Charset IBM500 = Charset.forName("IBM500");

    private static TagDecoder.Tag tag(String hex) throws IOException {
        return TagDecoder.decode(HexFormat.of().parseHex(hex.replace(" ", "")), IBM500);
    }

    @Test void switchesCharacterSetsAndPreservesQualifier() throws IOException {
        var tag = tag("0601ffff01f4 06020b00c1c2 0601000004b8 05020c0050 07360000c3a421 0a800000000500000006");
        assertEquals("AB", tag.name());
        assertEquals("ä!", tag.value());
        assertEquals(StandardCharsets.UTF_8, tag.valueCharset());
        assertEquals("P", tag.process());
        assertEquals(new TagDecoder.Qualifier(5, 6), tag.qualifier());
        assertNull(tag.reference());
        assertNull(tag("05020b00c1 04360000").value());
    }

    @Test void rejectsBadTripletsAndUnknownEncoding() {
        for (String invalid : new String[]{
                "", "00", "0201", "04020b00", "05020b00c1", "05020b00c1 043600",
                "05020b00c1 04360000 04360000", "05020b00c1 05020b00c2 04360000",
                "05020b00c1 06010000ffff 05360000c1", "05020b00c1 0601000004b0 05360000c1",
                "05020b00c1 04360000 0a808000000000000000", "05020b00c1 04360000 05028700c1 05020d00c2"}) {
            assertThrows(IOException.class, () -> tag(invalid), invalid);
        }
    }

    @Test void honorsScopedDefaultsAndKeepsRepeatedNamesInSourceOrder() throws IOException {
        var input = new ByteArrayOutputStream();
        field(input, 0xd3a8a8, "c1c1c1c1c1c1c1c10000 0601000004b8");
        field(input, 0xd3a8ad, "2020202020202020");
        field(input, 0xd3a090, "05020b0041 0536000031");
        field(input, 0xd3a090, "05020b0041 0536000032");
        field(input, 0xd3a8af, "2020202020202020 0601000004b0");
        field(input, 0xd3a8c9, "");
        field(input, 0xd3a6af, "00000bb80bb80009f6000ce4000000");
        field(input, 0xd3a9c9, "");
        field(input, 0xd3a090, "06020b000041 063600000033");
        field(input, 0xd3a9af, "");
        field(input, 0xd3a090, "05020b0041 0536000034");
        field(input, 0xd3a9ad, "");
        field(input, 0xd3a9a8, "");
        var decoder = new TagDecoder(IBM500);
        var values = new ArrayList<String>();
        AfpScanner.scan(new ByteArrayInputStream(input.toByteArray()), AfpScanner.Mode.COMPATIBLE, entry -> {
            var tag = decoder.accept(entry);
            if (tag != null) values.add(tag.name() + "=" + tag.value());
        }, diagnostic -> fail(diagnostic.message()));
        assertEquals(java.util.List.of("A=1", "A=2", "A=3", "A=4"), values);
        assertEquals(IBM500, decoder.currentCharset());
    }

    @Test void unsupportedEnvelopeMustNotLeakAnOuterEncodingIntoTheTag() throws IOException {
        var input = new ByteArrayOutputStream();
        field(input, 0xd3a8a8, "");
        field(input, 0xd3a8ad, "c1c1c1c1c1c1c1c1 06010000ffff");
        field(input, 0xd3a090, "05020b00c1 05360000c2");
        field(input, 0xd3a090, "0601000004b8 05020b0041 0536000042");
        field(input, 0xd3a9ad, "");
        field(input, 0xd3a9a8, "");
        var decoder = new TagDecoder(IBM500);
        var errors = new ArrayList<Long>();
        var values = new ArrayList<String>();
        AfpScanner.scan(new ByteArrayInputStream(input.toByteArray()), AfpScanner.Mode.COMPATIBLE, entry -> {
            try {
                var tag = decoder.accept(entry);
                if (tag != null) values.add(tag.value());
            } catch (IOException e) {
                errors.add(entry.ordinal());
            }
        }, diagnostic -> fail(diagnostic.message()));
        assertEquals(java.util.List.of(2L, 3L), errors);
        assertEquals(java.util.List.of("B"), values);
        assertEquals(IBM500, decoder.currentCharset());
    }

    static void field(ByteArrayOutputStream out, int id, String hex) throws IOException {
        new StructuredField(id, 0, 0, HexFormat.of().parseHex(hex.replace(" ", ""))).write(out);
    }
}
