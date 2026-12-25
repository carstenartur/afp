package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IocaParameterReaderTest {
    @Test void preservesShortAndExtendedParameters() throws IOException {
        var ids=new ArrayList<Integer>();
        var sizes=new ArrayList<Integer>();
        IocaParameterReader.read(new byte[]{0x70,0,(byte)0xfe,(byte)0x92,0,2,1,2,(byte)0x71,0},
                (id,body)->{ids.add(id);sizes.add(body.length);});
        assertEquals(List.of(0x70,0xfe92,0x71),ids);
        assertEquals(List.of(0,2,0),sizes);
    }
    @Test void rejectsTruncatedParameters() {
        assertThrows(IOException.class,()->IocaParameterReader.read(new byte[]{(byte)0xfe,1},(id,body)->{}));
        assertThrows(IOException.class,()->IocaParameterReader.read(new byte[]{0x70,2,1},(id,body)->{}));
    }
}
