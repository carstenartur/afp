package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IocaImageSizeTest {
    @Test void decodesIndependentResolutions() throws IOException {
        var size=IocaImageSize.read(new byte[]{0,11,(byte)184,5,(byte)220,1,44,0,(byte)150});
        assertEquals(300,size.width());
        assertEquals(150,size.height());
        assertEquals(72.0,size.pointWidth());
        assertEquals(72.0,size.pointHeight());
        assertThrows(IOException.class,()->IocaImageSize.read(new byte[9]));
    }
}
