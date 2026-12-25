package io.github.carstenartur.afp.model;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CcittGroup4CodecTest {
    @Test void decodesTwoWhiteRows() throws IOException {
        // Two vertical-zero codes (1,1), followed by two 12-bit EOL codes (EOFB).
        byte[] strip={(byte)0xc0,0x04,0x00,0x40};
        var pixels=new CcittGroup4Codec(true).decode(strip,8,2,16);
        assertEquals(16,pixels.argb().length);
        for(int pixel:pixels.argb()) assertEquals(0xffffffff,pixel);
        assertThrows(IOException.class,()->new CcittGroup4Codec(true).decode(strip,8,2,15));
    }
}
