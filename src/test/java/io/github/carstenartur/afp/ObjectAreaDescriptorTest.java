package io.github.carstenartur.afp;
import java.io.IOException;
import io.github.carstenartur.afp.model.ObjectArea;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectAreaDescriptorTest {
    @Test void resolvesTripletGeometry() throws IOException {
        byte[] body={8,0x4b,0,0,11,(byte)184,5,(byte)220,9,0x4c,2,0,2,88,0,0,75};
        var descriptor=ObjectAreaDescriptor.read(body);
        assertEquals(new ObjectArea(-72,72,144,36),descriptor.resolve(new ObjectAreaPosition(-300,150)));
        assertThrows(IOException.class,()->ObjectAreaDescriptor.read(java.util.Arrays.copyOf(body,16)));
    }
}
