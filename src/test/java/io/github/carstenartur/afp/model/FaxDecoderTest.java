package io.github.carstenartur.afp.model;

import java.io.IOException;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FaxDecoderTest {
    @Test void matchesDesktopCodecsForTwoColorStrips() throws IOException {
        for (var mode:FaxDecoder.Mode.values()) {
            var strip=HexFormat.of().parseHex(switch (mode) {
                case GROUP3 -> "001b60036c";
                case MIXED -> "001db00160";
                case GROUP4 -> "36f0010010";
            });
            RasterCodec desktop=switch(mode) {
                case GROUP3 -> new CcittGroup3Codec(true,false,false);
                case MIXED -> new CcittGroup3Codec(true,true,false);
                case GROUP4 -> new CcittGroup4Codec(true);
            };
            var portable=new FaxDecoder(mode);
            var expected=desktop.decode(strip,8,2,16);
            assertEquals(expected,portable.decode(strip,8,2,16));
            assertThrows(IOException.class,()->portable.decode(strip,8,2,15));
            assertThrows(IOException.class,()->portable.decode(new byte[]{0},8,2,16));
        }
    }
}
