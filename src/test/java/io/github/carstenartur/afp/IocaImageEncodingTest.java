package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IocaImageEncodingTest {
    @Test void acceptsOnlyExplicitRawEncoding() throws IOException {
        var encoding=IocaImageEncoding.read(new byte[]{3,1});
        assertEquals(3,encoding.compression());
        encoding.requireUncompressedRowAligned();
        assertThrows(IOException.class,()->IocaImageEncoding.read(new byte[]{(byte)0x83,1}).requireUncompressedRowAligned());
        assertThrows(IOException.class,()->IocaImageEncoding.read(new byte[]{3,2}).requireUncompressedRowAligned());
        assertThrows(IOException.class,()->IocaImageEncoding.read(new byte[]{3}));
    }
}
