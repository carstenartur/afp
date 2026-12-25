package io.github.carstenartur.afp.render;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DocumentReadersTest {
    private static DocumentReaderProvider provider() {
        return new DocumentReaderProvider() {
            @Override public String format() { return "synthetic"; }
            @Override public DocumentReader create() {
                return (input, receiver) -> {
                    int width;
                    while ((width = input.read()) != -1) {
                        receiver.render(new PageModel(width, 10, List.of()));
                    }
                };
            }
        };
    }

    @Test void streamsPagesToBackend() throws IOException {
        var reader = DocumentReaders.select(" SYNTHETIC ", List.of(provider()));
        var pages = new ArrayList<PageModel>();
        reader.read(new ByteArrayInputStream(new byte[]{10, 20}), pages::add);
        assertEquals(List.of(10.0, 20.0), pages.stream().map(PageModel::width).toList());
    }

    @Test void rejectsAmbiguousAndUnknownFormats() {
        assertThrows(IllegalStateException.class,
                () -> DocumentReaders.select("synthetic", List.of(provider(), provider())));
        assertThrows(IllegalArgumentException.class,
                () -> DocumentReaders.select("unknown", List.of(provider())));
    }
}
