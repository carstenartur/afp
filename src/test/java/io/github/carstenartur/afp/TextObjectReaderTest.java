package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextObjectReaderTest {
    private static TextObjectReader reader() {
        var font = new FontResource("Serif", StandardCharsets.UTF_8, 12, Map.of());
        return new TextObjectReader(font, new PageGeometry(600, 300, 6, 3),
                new PageFontResources(Map.of(), Map.of()));
    }

    @Test void decodesTextWithIndependentAxisScales() throws IOException {
        var reader = reader();
        reader.data(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,0,10,
                4,(byte)0xd3,0,20,3,(byte)0xda,65});
        var marks = new ArrayList<PageModel.Mark>();
        reader.finish(marks);
        assertEquals(java.util.List.of(new PageModel.Text(60,60,"A","Serif",12,0xff000000)), marks);
    }

    @Test void rejectsTextWithoutPosition() {
        assertThrows(IOException.class, () -> reader().data(
                new byte[]{0x2b,(byte)0xd3,3,(byte)0xda,65}));
    }
}
