package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.PageModel;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class LayoutFixtureAssertions {
    private LayoutFixtureAssertions() {}

    static void verify(PageModel page, int number) {
        assertTrue(number == 1 || number == 2, "Unexpected page " + number);
        assertEquals(number == 1 ? 595.276 : 841.890, page.width(), 0.6);
        assertEquals(number == 1 ? 841.890 : 595.276, page.height(), 0.6);
        var words = new ArrayList<String>();
        for (var mark : page.marks()) {
            var base = mark instanceof PageModel.Positioned positioned ? positioned.mark() : mark;
            if (base instanceof PageModel.Text text) words.add(text.value());
        }
        String actual = String.join(" ", words).replaceAll("\\s+", " ");
        var expected = number == 1
                ? List.of("Layout reference", "Centered text", "Right aligned text",
                          "Indented text 12345", "Item", "Amount", "Example", "42.50")
                : List.of("Landscape reference", "Second layout and independent page geometry");
        for (String phrase : expected)
            assertTrue(actual.contains(phrase), "Missing phrase: " + phrase + " in " + actual);
    }
}
