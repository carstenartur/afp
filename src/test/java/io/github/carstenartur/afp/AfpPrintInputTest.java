// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.analysis.PrintInput;
import io.github.carstenartur.document.analysis.PrintJob.Appearance;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AfpPrintInputTest {
    private static byte[] twoPages(Charset encoding) throws IOException {
        var line = new AfpFixtures.Line(4, 25, "A5".getBytes(encoding));
        return AfpFixtures.document(List.of(
                new AfpFixtures.Page(720, 720, 72, 72, List.of(line)),
                new AfpFixtures.Page(720, 720, 144, 72, List.of())));
    }

    private static ByteArrayInputStream borrowed(byte[] data) {
        return new ByteArrayInputStream(data) {
            @Override public void close() { fail("The caller owns the input"); }
        };
    }

    @Test void discoversProviderAndUsesEachPageDescriptor() throws IOException {
        var provider = PrintInput.require("AFP");
        assertEquals("afp", provider.format());
        var data = twoPages(Charset.forName("IBM500"));
        var text = new ArrayList<String>();
        provider.source(borrowed(data), 612, 792).emit(page ->
                page.structure().nodes().forEach(node -> text.add(node.text())));
        assertEquals(List.of("A5"), text);
        var pages = provider.analyze(borrowed(data), 612, 792, 72, false).pages();
        assertEquals(2, pages.size());
        var first = pages.getFirst();
        assertEquals(1, first.number());
        assertEquals(72, first.width());
        assertEquals(72, first.height());
        assertEquals(Appearance.GRAY, first.coverage().appearance());
        assertEquals("RGB_ESTIMATE", first.coverage().method());
        assertEquals(List.of("Monospaced"), first.resources().fonts());
        assertEquals(1, first.findings().stream().filter(f -> f.code().equals("FONT_SUBSTITUTION")
                && f.message().contains("IBM500")).count());
        var second = pages.getLast();
        assertEquals(2, second.number());
        assertEquals(144, second.width());
        assertEquals(Appearance.BLANK, second.coverage().appearance());
        assertFalse(second.findings().stream().anyMatch(f -> f.code().equals("FONT_SUBSTITUTION")));
        assertTrue(second.findings().stream().anyMatch(f -> f.code().equals("MEDIA_CHANGE")));
    }

    @Test void honorsExplicitReaderAndDoesNotMaskMissingFonts() throws IOException {
        byte[] data = twoPages(StandardCharsets.US_ASCII);
        var font = new FontResource("Monospaced", StandardCharsets.US_ASCII, 10, Map.of());
        var configured = new AfpPrintInput(new AfpPageReader(font));
        var text = new ArrayList<String>();
        configured.source(borrowed(data), 72, 72).emit(page ->
                page.structure().nodes().forEach(node -> text.add(node.text())));
        assertEquals(List.of("A5"), text);
        var first = configured.analyze(borrowed(data), 72, 72, 72, false).pages().getFirst();
        assertFalse(first.findings().stream().anyMatch(f -> f.code().equals("FONT_SUBSTITUTION")));
        var strict = new AfpPrintInput(new AfpPageReader());
        assertThrows(IOException.class, () -> strict.analyze(borrowed(data), 72, 72, 72, false));
    }

    @Test void rejectsUnsupportedPlatesAndTruncatedInput() throws IOException {
        var provider = PrintInput.require("afp");
        var data = twoPages(Charset.forName("IBM500"));
        var input = borrowed(data);
        assertThrows(IllegalArgumentException.class, () -> provider.analyze(input, 72, 72, 72, true));
        assertEquals(data.length, input.available());
        var truncated = borrowed(Arrays.copyOf(data, data.length - 1));
        assertThrows(IOException.class, () -> provider.analyze(truncated, 72, 72, 72, false));
    }
}
