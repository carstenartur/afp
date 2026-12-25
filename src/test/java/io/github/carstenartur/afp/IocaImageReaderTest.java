package io.github.carstenartur.afp;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IocaImageReaderTest {
    @Test void derivesGeometryAndDecodesPixels() throws IOException {
        var reader=new IocaImageReader(100,true);
        IocaParameterReader.read(new byte[]{(byte)0x91,0,(byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                (byte)0x95,2,3,1,(byte)0xfe,(byte)0x92,0,2,(byte)0x80,1,(byte)0x93,0},reader);
        var image=reader.finish(10,20);
        assertEquals(0xff000000,image.argb()[0]);
        assertEquals(0xff000000,image.argb()[15]);
        assertEquals(0xffffffff,image.argb()[1]);
    }
    @Test void rejectsMissingDescriptors() throws IOException {
        var reader=new IocaImageReader(100,true);
        reader.parameter(0x91,new byte[0]);
        assertThrows(IOException.class,()->reader.parameter(0xfe92,new byte[]{1}));
    }
}
