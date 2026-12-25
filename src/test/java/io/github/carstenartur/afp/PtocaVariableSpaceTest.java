package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaVariableSpaceTest {
    @Test void positionsRunsAcrossConsecutiveSpaces() throws IOException {
        var font = new FontResource("SansSerif", StandardCharsets.US_ASCII, 12,
                Map.of((int) 'A', 5.0, (int) 'B', 6.0));
        var interpreter = new PtocaTextInterpreter(font, 0.5, 1);
        interpreter.absoluteInline(20);
        interpreter.absoluteBaseline(30);
        interpreter.variableSpaceIncrement(8);
        interpreter.transparentData("A  B".getBytes(StandardCharsets.US_ASCII));
        assertEquals(2, interpreter.marks().size());
        assertEquals(10.0, interpreter.marks().get(0).x());
        assertEquals(23.0, interpreter.marks().get(1).x());
    }

    @Test void rejectsMissingMetricsWithoutPublishingPartialMarks() {
        var interpreter = new PtocaTextInterpreter(StandardCharsets.US_ASCII, "SansSerif", 12, 1, 1);
        interpreter.absoluteInline(0);
        interpreter.absoluteBaseline(20);
        interpreter.variableSpaceIncrement(4);
        assertThrows(IOException.class, () -> interpreter.transparentData("A B".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(interpreter.marks().isEmpty());
    }
}
