package io.github.carstenartur.afp.model;
import java.io.IOException;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RasterCodecRegistryTest {
    @Test void selectsExplicitCodecAndSnapshotsRegistration() throws IOException {
        var codecs=new HashMap<String,RasterCodec>();
        codecs.put("black-one",BilevelRaster.codec(true));
        codecs.put("white-one",BilevelRaster.codec(false));
        var registry=new RasterCodecRegistry<>(codecs);
        codecs.clear();
        assertEquals(0xff000000,registry.require("black-one").decode(new byte[]{(byte)128},1,1,1).argb()[0]);
        assertEquals(0xffffffff,registry.require("white-one").decode(new byte[]{(byte)128},1,1,1).argb()[0]);
        assertThrows(IOException.class,()->registry.require("unknown"));
    }
}
