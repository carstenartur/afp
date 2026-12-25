package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectAreaPositionTest {
    @Test void decodesSignedOffsets() throws IOException {
        byte[] body=new byte[24];
        body[0]=1; body[1]=23; body[4]=100;
        body[5]=(byte)255; body[6]=(byte)255; body[7]=(byte)246;
        assertEquals(new ObjectAreaPosition(100,-10),ObjectAreaPosition.read(body));
        body[8]=1;
        assertThrows(IOException.class,()->ObjectAreaPosition.read(body));
    }
}
