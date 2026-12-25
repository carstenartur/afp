package io.github.carstenartur.afp;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IocaImageContentTest {
    @Test void accumulatesSplitRasterRows() throws IOException {
        var content=new IocaImageContent(9,2,true,100);
        content.append(new byte[]{(byte)0x80});
        assertThrows(IOException.class,()->content.finish(0,0,9,2));
        content.append(new byte[]{0,0,(byte)0x80});
        var image=content.finish(0,0,9,2);
        assertEquals(0xff000000,image.argb()[0]);
        assertEquals(0xff000000,image.argb()[17]);
        assertThrows(IOException.class,()->content.append(new byte[0]));
    }
    @Test void variableEncodedLengthUsesIndependentBudget() throws IOException {
        var limits=new io.github.carstenartur.afp.model.RasterLimits(3,8);
        var content=new IocaImageContent(8,1,(data,w,h,max)->{
            assertArrayEquals(new byte[]{1,2,3},data);
            return new io.github.carstenartur.afp.model.RasterPixels(w,h,new int[8]);
        },limits,false);
        content.append(new byte[]{1,2});
        assertThrows(IOException.class,()->content.append(new byte[]{3,4}));
        content.append(new byte[]{3});
        assertEquals(8,content.finish(0,0,8,1).argb().length);
    }
    @Test void rejectsExcessBeforeAllocation() throws IOException {
        var content=new IocaImageContent(8,1,true,8);
        assertThrows(IOException.class,()->content.append(new byte[2]));
        assertThrows(IOException.class,()->new IocaImageContent(100000,100000,true,100));
    }
}
