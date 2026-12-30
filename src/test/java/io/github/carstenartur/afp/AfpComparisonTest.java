// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.desktop.PageComparison;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpComparisonTest {
    @TempDir Path temp;
    private final AfpPageReader reader = new AfpPageReader(
            new FontResource("Monospaced", StandardCharsets.US_ASCII, 12, Map.of()));

    private Path job(String text, int count) throws IOException {
        var line = new AfpFixtures.Line(10, 70, text.getBytes(StandardCharsets.US_ASCII));
        var page = new AfpFixtures.Page(3000, 3000, 540, 860, List.of(line));
        return Files.write(Files.createTempFile(temp, "job", ".afp"),
                AfpFixtures.document(Collections.nCopies(count, page)));
    }

    @Test void reportsInkTextAndMissingPagesSeparately() throws IOException {
        var left = job("A", 2);
        var right = job("B", 1);
        var settings = PageComparison.Options.DEFAULT;
        assertTrue(AfpComparison.compare(left, left, reader, settings).identical());
        var result = AfpComparison.compare(left, right, reader, settings);
        assertEquals(2, result.leftPages());
        assertEquals(1, result.rightPages());
        assertTrue(result.pages().getFirst().difference().structureChanged());
        assertTrue(result.pages().getFirst().difference().changedPixels() > 0);
        assertEquals(2, AfpComparison.compare(right, left, reader, settings).rightPages());
        var mask = new PageComparison.Options(96, 0, List.of(new PageComparison.Box(0, 0, 200, 300)));
        var masked = AfpComparison.compare(left, right, reader, mask);
        assertEquals(0, masked.pages().getFirst().difference().changedPixels());
        assertFalse(masked.identical());
        assertThrows(IllegalArgumentException.class, () -> new PageComparison.Options(0, 256, List.of()));
    }

    @Test void catchesAnInvisibleNopAndPropagatesFailures() throws IOException {
        var left = job("A", 1);
        byte[] raw = Files.readAllBytes(left);
        var data = new ByteArrayOutputStream();
        data.write(raw, 0, 9);
        new StructuredField(0xd3eeee, 0, 0, new byte[]{42}).write(data);
        data.write(raw, 9, raw.length-9);
        var right = Files.write(temp.resolve("nop"), data.toByteArray());
        var options = PageComparison.Options.DEFAULT;
        var diff = AfpComparison.compare(left, right, reader, options);
        assertTrue(diff.pages().isEmpty());
        assertTrue(diff.changedFields().contains(AfpComparison.Kind.METADATA));
        assertFalse(diff.identical());
        var broken = Files.write(temp.resolve("bad"), new byte[]{0x5a});
        assertThrows(IOException.class, () -> AfpComparison.compare(left, broken, reader, options));
        assertThrows(IOException.class, () -> AfpComparison.compare(broken, left, reader, options));
    }
}
