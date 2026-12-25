package io.github.carstenartur.afp;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IocaBilevelInterpreterTest {
    @Test void decodesFramedImageData() throws IOException {
        var reader=new IocaBilevelInterpreter(8,2,true,100);
        IocaParameterReader.read(new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,(byte)0xfe,(byte)0x92,0,1,(byte)0x80},reader);
        IocaParameterReader.read(new byte[]{(byte)0xfe,(byte)0x92,0,1,1,(byte)0x93,0,0x71,0},reader);
        var image=reader.finish(0,0,8,2);
        assertEquals(0xff000000,image.argb()[0]);
        assertEquals(0xff000000,image.argb()[15]);
        assertEquals(0xffffffff,image.argb()[1]);
    }
    @Test void rejectsDataOutsideContentAndUnclosedContent() throws IOException {
        var reader=new IocaBilevelInterpreter(8,1,true,100);
        assertThrows(IOException.class,()->reader.parameter(0xfe92,new byte[]{1}));
        reader.parameter(0x70,new byte[0]);
        reader.parameter(0x91,new byte[]{(byte)0xff});
        reader.parameter(0xfe92,new byte[]{1});
        assertThrows(IOException.class,()->reader.finish(0,0,8,1));
    }
}
