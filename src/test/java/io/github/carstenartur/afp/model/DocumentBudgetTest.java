package io.github.carstenartur.afp.model;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DocumentBudgetTest {
    @Test void accumulatesIndependentBudgetsWithoutOverflow() throws IOException {
        var budget=new DocumentBudget(100,10);
        budget.reserveRaster(5,10);
        budget.reserveRaster(5,10);
        assertThrows(IOException.class,()->budget.reserveRaster(1,1));
        budget.reserveEncodedBytes(9);
        assertThrows(IOException.class,()->budget.reserveEncodedBytes(2));
        budget.reserveEncodedBytes(1);
        assertThrows(IOException.class,()->budget.reserveEncodedBytes(1));
    }
}
