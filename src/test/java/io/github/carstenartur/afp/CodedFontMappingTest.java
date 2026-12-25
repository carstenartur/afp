package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CodedFontMappingTest {
    @Test void decodesNamedResourceAndRejectsTruncation() throws IOException {
        var charset=Charset.forName("IBM037");
        byte[] group={0,18,12,2,(byte)0x84,0,0,0,0,0,0,0,0,0,4,0x24,5,2};
        System.arraycopy("FONT0001".getBytes(charset),0,group,6,8);
        assertEquals(Map.of(2,"FONT0001"),CodedFontMapping.read(group,charset));
        assertThrows(IOException.class,()->CodedFontMapping.read(java.util.Arrays.copyOf(group,17),charset));
        byte[] duplicate=new byte[36];
        System.arraycopy(group,0,duplicate,0,18);
        System.arraycopy(group,0,duplicate,18,18);
        assertThrows(IOException.class,()->CodedFontMapping.read(duplicate,charset));
    }
}
