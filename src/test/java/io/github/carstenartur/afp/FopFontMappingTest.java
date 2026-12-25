package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FopFontMappingTest {
    private static final String GROUP =
            "00220c028600c3f0c8f2f0f0c2f00c028500e3f1e5f1f0f5f0f00426000004240501";
    @Test void decodesIndependentFopMappings() throws IOException {
        byte[] body = HexFormat.of().parseHex(GROUP +
                "00220c028600c3f0c8f2f0f0f0f00c028500e3f1e5f1f0f5f0f00426000004240502");
        var charset = Charset.forName("IBM037");
        var mappings = CodedFontMapping.readReferences(body, charset);
        assertEquals(2, mappings.size());
        assertEquals(new CodedFontMapping.CharacterSetReference("C0H200B0", "T1V10500", 0), mappings.get(1));
        assertEquals(new CodedFontMapping.CharacterSetReference("C0H20000", "T1V10500", 0), mappings.get(2));
        assertThrows(IOException.class, () -> CodedFontMapping.read(body, charset));
    }

    @Test void rejectsDuplicateLocalMapping() {
        byte[] body = HexFormat.of().parseHex(GROUP + GROUP);
        assertThrows(IOException.class, () -> CodedFontMapping.readReferences(body, Charset.forName("IBM037")));
    }
}
