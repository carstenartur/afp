package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresentationTextDescriptorTest {
    private static byte[] fixture() {
        return HexFormat.of().parseHex("0000096009600007c0000af60000");
    }

    @Test void decodesFopDescriptor() throws IOException {
        var descriptor = PresentationTextDescriptor.read(fixture());
        assertEquals(0.3, descriptor.inlineScale(), 1e-12);
        assertEquals(0.3, descriptor.baselineScale(), 1e-12);
        assertEquals(1984, descriptor.inlineExtent());
        assertEquals(2806, descriptor.baselineExtent());
    }

    @Test void rejectsUnsupportedAndInvalidDescriptors() {
        assertThrows(IOException.class, () -> PresentationTextDescriptor.read(new byte[13]));
        byte[] invalid = fixture();
        invalid[2] = 0;
        invalid[3] = 0;
        assertThrows(IOException.class, () -> PresentationTextDescriptor.read(invalid));
        byte[] unsupported = fixture();
        unsupported[13] = 1;
        assertThrows(IOException.class, () -> PresentationTextDescriptor.read(unsupported));
    }

    @Test void preservesPageDimensionsAndResetsTextScale() throws IOException {
        var page = new PageEnvironment();
        assertThrows(IOException.class, () -> page.textDescriptor(fixture()));
        byte[] geometry = HexFormat.of().parseHex("0000007800f0000064000064000000");
        page.beginPage();
        page.beginEnvironment();
        page.descriptor(geometry);
        page.textDescriptor(fixture());
        assertThrows(IOException.class, () -> page.textDescriptor(fixture()));
        page.endEnvironment();
        assertEquals(page.geometry().width(), page.textGeometry().width());
        assertEquals(page.geometry().height(), page.textGeometry().height());
        assertEquals(0.3, page.textGeometry().inlineScale(), 1e-12);
        page.endPage();
        page.beginPage();
        page.beginEnvironment();
        page.descriptor(geometry);
        page.endEnvironment();
        assertEquals(page.geometry(), page.textGeometry());
    }
}
