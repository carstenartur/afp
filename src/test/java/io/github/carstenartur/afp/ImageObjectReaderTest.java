package io.github.carstenartur.afp;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import io.github.carstenartur.afp.model.DocumentLimits;
import static org.junit.jupiter.api.Assertions.*;

class ImageObjectReaderTest {
    @Test void rejectsUnsupportedField() {
        var reader = new ImageObjectReader(DocumentLimits.DEFAULT.newBudget(),new IocaImageReader(16_000_000,true));
        assertThrows(IOException.class, () -> reader.field(field(0xd3a89b)));
    }

    @Test void rejectsIncompleteEnvironmentAndPrematureData() throws IOException {
        var reader = new ImageObjectReader(DocumentLimits.DEFAULT.newBudget(),new IocaImageReader(16_000_000,true));
        reader.field(field(0xd3a8c7));
        assertThrows(IOException.class, () -> reader.field(field(0xd3eefb)));
        assertThrows(IOException.class, () -> reader.field(field(0xd3a9c7)));
        assertThrows(IOException.class, reader::finish);
    }

    private static StructuredField field(int identifier) {
        return new StructuredField(identifier, 0, 0, new byte[0]);
    }
}
