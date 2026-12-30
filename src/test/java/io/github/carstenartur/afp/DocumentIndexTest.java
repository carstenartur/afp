// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.TagDecoderTest.field;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class DocumentIndexTest {
    private static final Charset IBM500 = Charset.forName("IBM500");
    private static final String NAME = "0502ca00c1";

    private static DocumentIndex.Element element(String hex) throws IOException {
        return DocumentIndex.decode(HexFormat.of().parseHex(hex.replace(" ", "")), IBM500);
    }

    @Test void readsUnsignedLowWordFirstAndExternalSentinel() throws IOException {
        var iel = element(NAME + " 05020d00c2 0a2dffffffff80000001 0657000000aa"
                + " 065800000002 0a590000000300000001 05028d00d4");
        assertEquals("A", iel.name());
        assertEquals("M", iel.mediumMap());
        assertEquals(new BigInteger("80000001ffffffff",16), iel.byteOffset());
        assertEquals(BigInteger.valueOf(170), iel.byteExtent());
        assertEquals(BigInteger.TWO, iel.fieldOffset());
        assertEquals(new BigInteger("100000003",16), iel.fieldExtent());
        assertEquals(new TagDecoder.Reference(TagDecoder.Kind.PAGE_GROUP, "B"), iel.reference());
        assertNull(element(NAME + " 062dffffffff").byteOffset());
    }

    @Test void rejectsMissingOrAmbiguousIndexReferences() {
        for (String invalid : new String[]{NAME, "062d00000001", NAME + NAME + "062d00000001",
                NAME + "032d01", NAME + "062dffffffff062d00000001"}) {
            assertThrows(IOException.class, () -> element(invalid));
        }
    }

    @Test void tagInheritsPageOfLastIndexElementUnlessExplicitlyOverridden() throws IOException {
        var input = new ByteArrayOutputStream();
        field(input, 0xd3a8a7, "c9d5c4c5e7f0f0f1 05028300c4");
        field(input, 0xd3b2a7, NAME + " 05028700d7 062d0000000a");
        String tle = "05020b00c1 05360000c2";
        field(input, 0xd3a090, tle);
        field(input, 0xd3a090, tle + " 05020d00c7");
        field(input, 0xd3a090, tle);
        field(input, 0xd3a9a7, "ffffffffffffffff");
        var decoder = new TagDecoder(IBM500);
        var references = new ArrayList<TagDecoder.Reference>();
        AfpScanner.scan(new ByteArrayInputStream(input.toByteArray()), AfpScanner.Mode.COMPATIBLE, entry -> {
            var tag = decoder.accept(entry);
            if (tag != null) {
                assertEquals("INDEX001", decoder.indexName());
                assertEquals("D", decoder.documentReference());
                assertEquals("A", decoder.lastElement().name());
                references.add(tag.reference());
            }
        }, diagnostic -> fail(diagnostic.message()));
        var page = new TagDecoder.Reference(TagDecoder.Kind.PAGE, "P");
        var group = new TagDecoder.Reference(TagDecoder.Kind.PAGE_GROUP, "G");
        assertEquals(java.util.List.of(page, group, page), references);
        assertNull(decoder.lastElement());
        assertNull(decoder.indexName());
    }

    @Test void rejectsAnUnmatchedIndexName() throws IOException {
        var out = new ByteArrayOutputStream();
        field(out, 0xd3a8a7, "c9d5c4c5e7f0f0f1");
        field(out, 0xd3a9a7, "c9d5c4c5e7f0f0f2");
        var decoder = new TagDecoder(IBM500);
        assertThrows(IOException.class, () -> AfpScanner.scan(new ByteArrayInputStream(out.toByteArray()),
                AfpScanner.Mode.COMPATIBLE, decoder::accept, d -> fail(d.message())));
        assertNull(decoder.indexName());
    }
}
