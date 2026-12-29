package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectEnvironmentTest {
    @Test void rejectsIncompleteAndLateEnvironments() throws IOException {
        var env=new ObjectEnvironment();
        env.begin();
        assertThrows(IOException.class,env::begin);
        assertThrows(IOException.class,env::end);
        assertThrows(IOException.class,env::data);
        assertThrows(IOException.class,env::area);
        var next=new ObjectEnvironment();
        next.data();
        assertTrue(next.area().isEmpty());
        assertThrows(IOException.class,next::begin);
    }

    private static ObjectEnvironment positioned(String width) throws IOException {
        var env=new ObjectEnvironment();
        var hex=java.util.HexFormat.of();
        env.begin();
        env.descriptor(hex.parseHex("034301084b000009600960094c02000010000008"));
        env.position(hex.parseHex("011700000000000000002d000000000000000000002d0000"));
        env.mapping(hex.parseHex("0005030400"));
        env.imageDescriptor(hex.parseHex("0009600960"+width+"0008"));
        return env;
    }

    @Test void positionDoesNotStretchOrClip() throws IOException {
        var small=positioned("0008");
        small.end();
        assertEquals(2.4,small.area().orElseThrow().width(),1e-8);
        assertThrows(IOException.class,()->positioned("0011").end());
    }
}
