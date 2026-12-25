package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PtocaMarginTest {
    @Test void decodesChainedMarginAndAbsolutePositionSeparately() throws IOException {
        var events = new ArrayList<String>();
        PtocaReader.read(HexFormat.of().parseHex("2bd304c1006404c600c8"), new PtocaReader.Listener() {
            @Override public void inlineMargin(int coordinate) { events.add("margin:" + coordinate); }
            @Override public void absoluteInline(int coordinate) { events.add("position:" + coordinate); }
        });
        assertEquals(List.of("margin:100", "position:200"), events);
    }

    @Test void acceptsNopAndZeroVariableSpaceIncrement() throws IOException {
        PtocaReader.read(HexFormat.of().parseHex("2bd304c5000004f8abcd"), new PtocaReader.Listener() {});
    }

    @Test void rejectsNonzeroVariableSpaceIncrement() {
        assertThrows(IOException.class, () -> PtocaReader.read(
                HexFormat.of().parseHex("2bd304c40001"), new PtocaReader.Listener() {}));
    }

    @Test void rejectsInvalidMarginLength() {
        assertThrows(IOException.class, () -> PtocaReader.read(
                HexFormat.of().parseHex("2bd303c000"), new PtocaReader.Listener() {}));
    }

    @Test void rejectsMarginForUnsupportedListener() {
        assertThrows(IOException.class, () -> PtocaReader.read(
                HexFormat.of().parseHex("2bd304c00064"), new PtocaReader.Listener() {}));
    }
}
