package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageEnvironmentTest {
    @Test void validatesLifecycleAndResetsGeometry() throws IOException {
        var page = new PageEnvironment();
        byte[] descriptor = {0,0,0,120,0,120,0,0,100,0,0,100,0,0,0};
        assertThrows(UncheckedIOException.class, page::beginEnvironment);
        page.beginPage();
        assertFalse(page.ready());
        assertThrows(IOException.class, () -> page.descriptor(descriptor));
        page.beginEnvironment();
        assertThrows(UncheckedIOException.class, page::beginEnvironment);
        assertThrows(UncheckedIOException.class, page::endEnvironment);
        page.descriptor(descriptor);
        assertThrows(IOException.class, () -> page.descriptor(descriptor));
        assertFalse(page.ready());
        page.endEnvironment();
        assertTrue(page.ready());
        assertThrows(UncheckedIOException.class, page::beginEnvironment);
        page.endPage();
        assertFalse(page.ready());
        assertNull(page.geometry());
        page.beginPage();
        assertNull(page.geometry());
        assertThrows(UncheckedIOException.class, page::endPage);
    }
}
