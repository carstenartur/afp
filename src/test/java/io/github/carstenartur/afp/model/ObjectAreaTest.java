package io.github.carstenartur.afp.model;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectAreaTest {
    @Test void convertsIndependentUnitsAndSignedOffsets() {
        assertEquals(new ObjectArea(-72,72,144,36),ObjectArea.fromUnits(-300,150,600,75,3000,1500));
        assertThrows(IllegalArgumentException.class,()->ObjectArea.fromUnits(0,0,1,1,0,1));
        assertThrows(IllegalArgumentException.class,()->new ObjectArea(0,0,Double.NaN,1));
    }
}
