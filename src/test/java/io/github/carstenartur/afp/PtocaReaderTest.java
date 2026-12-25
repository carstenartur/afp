package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaReaderTest {
    @Test void decodesChainedControlsAndPreservesTextBytes() throws IOException {
        byte[] bytes = {0x2b,(byte)0xd3,4,(byte)0xc7,0,20,
                4,(byte)0xd3,0,40,4,(byte)0xda,(byte)0xc1,(byte)0xc2};
        var events = new ArrayList<Integer>();
        PtocaReader.read(bytes,new PtocaReader.Listener() {
            @Override public void absoluteInline(int x) { events.add(x); }
            @Override public void absoluteBaseline(int y) { events.add(y); }
            @Override public void transparentData(byte[] data) {
                assertArrayEquals(new byte[]{(byte)0xc1,(byte)0xc2},data);
                events.add(data.length);
            }
        });
        assertEquals(List.of(20,40,2),events);
    }

    @Test void rejectsMalformedOrUnsupportedSequences() {
        var listener = new PtocaReader.Listener() {};
        assertThrows(IOException.class, () -> PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc6,0},listener));
        assertThrows(IOException.class, () -> PtocaReader.read(new byte[]{0x2b,(byte)0xd3,2,(byte)0x80},listener));
        assertThrows(IOException.class, () -> PtocaReader.read(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,1},listener));
    }
}
