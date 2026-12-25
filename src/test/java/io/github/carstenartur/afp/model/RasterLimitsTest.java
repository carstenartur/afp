package io.github.carstenartur.afp.model;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RasterLimitsTest {
    @Test void independentlyBoundsInputAndOutput() throws IOException {
        var limits=new RasterLimits(10,100);
        limits.checkDimensions(10,10);
        limits.checkAppend(8,2);
        assertThrows(IOException.class,()->limits.checkDimensions(11,10));
        assertThrows(IOException.class,()->limits.checkAppend(8,3));
        assertThrows(IOException.class,()->limits.checkAppend(Integer.MAX_VALUE,Integer.MAX_VALUE));
        assertThrows(IOException.class,()->limits.checkDimensions(Integer.MAX_VALUE,Integer.MAX_VALUE));
    }
}
