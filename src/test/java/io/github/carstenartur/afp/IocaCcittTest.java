package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IocaCcittTest {
    @Test void decodesT6Segment() throws IOException {
        var reader=new IocaImageReader(100,true);
        IocaParameterReader.read(new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,
                (byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                (byte)0x95,2,(byte)0x82,1,(byte)0x96,1,1,
                (byte)0xfe,(byte)0x92,0,4,(byte)0xc0,4,0,0x40,(byte)0x93,0,0x71,0},reader);
        var image=reader.finish(10,20);
        assertEquals(16,image.argb().length);
        for(int pixel:image.argb()) assertEquals(0xffffffff,pixel);
        assertEquals(10.0,image.x());
        assertEquals(8.0,image.width());
    }
}
