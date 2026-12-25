package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IocaGroup3Test {
    @Test void decodesOneDimensionalT4() throws IOException {
        var reader=new IocaImageReader(100,true);
        IocaParameterReader.read(new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,
                (byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,1,
                (byte)0x95,2,(byte)0x80,1,(byte)0x96,1,1,
                (byte)0xfe,(byte)0x92,0,3,0,0x1b,0x60,(byte)0x93,0,0x71,0},reader);
        assertArrayEquals(new int[]{-1,-1,-1,-1,0xff000000,0xff000000,0xff000000,0xff000000},
                reader.finish(0,0).argb());
    }
}
