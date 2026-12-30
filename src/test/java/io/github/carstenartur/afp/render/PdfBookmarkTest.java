// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.render;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.pdf.PdfDocument;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class PdfBookmarkTest {
    private static final Page PAGE = new Page() {
        public double width() { return 100; }
        public double height() { return 200; }
        public void replay(Canvas canvas) {}
    };

    private static String object(String pdf, int id) {
        var m = Pattern.compile("(?m)^" + id + " 0 obj\\n(.*)\\nendobj").matcher(pdf);
        assertTrue(m.find(), "Missing object " + id);
        return m.group(1);
    }

    private static int ref(String entry, String key) {
        var m = Pattern.compile("/" + key + " (\\d+) 0 R").matcher(entry);
        assertTrue(m.find(), entry);
        return Integer.parseInt(m.group(1));
    }

    @Test void linksSiblingsParentsAndActualOutputPages() throws IOException {
        String title = "Größe 🖨 ) /A << /S /URI >>";
        for (boolean archive : new boolean[]{false, true}) {
            var data = new ByteArrayOutputStream();
            byte[] profile = archive ? ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData() : null;
            var doc = new PdfDocument(data, null, profile, new byte[16], 1 << 20);
            doc.bookmark(0, "One", 1);
            doc.bookmark(1, "Group", 1);
            doc.bookmark(2, title, 2);
            doc.bookmark(1, "Other", 2);
            doc.accept(PAGE);
            doc.accept(PAGE);
            doc.bookmark(0, "Two", 3);
            doc.accept(PAGE);
            doc.finish();

            var pdf = data.toString(StandardCharsets.ISO_8859_1);
            String catalog = object(pdf, 1);
            assertEquals(archive, catalog.contains("/OutputIntents"));
            int rootId = ref(catalog, "Outlines");
            String root = object(pdf, rootId);
            assertTrue(root.contains("/Type /Outlines"));
            assertTrue(root.contains("/Count 5"));
            int firstId = ref(root, "First"), lastId = ref(root, "Last");
            String first = object(pdf, firstId), last = object(pdf, lastId);
            assertEquals(rootId, ref(first, "Parent"));
            assertEquals(rootId, ref(last, "Parent"));
            assertEquals(lastId, ref(first, "Next"));
            assertEquals(firstId, ref(last, "Prev"));
            assertFalse(first.contains("/Prev "));
            assertFalse(last.contains("/Next "));
            assertTrue(first.contains("/Count 3"));

            int groupId = ref(first, "First"), otherId = ref(first, "Last");
            String group = object(pdf, groupId), other = object(pdf, otherId);
            assertEquals(firstId, ref(group, "Parent"));
            assertEquals(firstId, ref(other, "Parent"));
            assertEquals(groupId, ref(other, "Prev"));
            assertEquals(otherId, ref(group, "Next"));
            assertEquals(ref(group, "First"), ref(group, "Last"));
            assertTrue(group.contains("/Count 1"));
            String leaf = object(pdf, ref(group, "First"));
            assertEquals(groupId, ref(leaf, "Parent"));
            String hex = HexFormat.of().withUpperCase().formatHex(title.getBytes(StandardCharsets.UTF_16BE));
            assertTrue(leaf.contains("/Title <FEFF" + hex + ">"));
            assertFalse(leaf.contains("/URI"));
            String[] ids = object(pdf, 2).split("/Kids \\[")[1].split(" 0 R");
            assertTrue(first.contains("/Dest [" + ids[0] + " 0 R /Fit]"));
            assertTrue(leaf.contains("/Dest [" + ids[1].trim() + " 0 R /Fit]"));
            assertTrue(last.contains("/Dest [" + ids[2].trim() + " 0 R /Fit]"));
            assertThrows(IllegalStateException.class, () -> doc.bookmark(0, "Late", 1));
        }
    }

    @Test void rejectsInvalidEntriesWithoutCreatingAnOutline() throws IOException {
        var data = new ByteArrayOutputStream();
        var doc = new PdfDocument(data, null);
        assertThrows(IllegalArgumentException.class, () -> doc.bookmark(-1, "Bad", 1));
        assertThrows(IllegalArgumentException.class, () -> doc.bookmark(1, "Orphan", 1));
        assertThrows(IllegalArgumentException.class, () -> doc.bookmark(0, "Bad", 0));
        for (String invalid : List.of(" ", "a\0b", "x\uD800", "\uDC00", "x".repeat(257)))
            assertThrows(IllegalArgumentException.class, () -> doc.bookmark(0, invalid, 1));
        doc.accept(PAGE);
        doc.finish();
        assertFalse(data.toString(StandardCharsets.ISO_8859_1).contains("/Outlines"));
    }

    @Test void rejectsExcessDepthAndDanglingPageDestinations() throws IOException {
        var doc = new PdfDocument(new ByteArrayOutputStream(), null);
        for (int i = 0; i <= 65; i++) doc.bookmark(i, "Child", 1);
        assertThrows(IllegalArgumentException.class, () -> doc.bookmark(66, "Too deep", 1));
        doc.bookmark(0, "Last", 2);
        assertThrows(IllegalArgumentException.class, () -> doc.bookmark(2, "Skipped level", 1));
        doc.accept(PAGE);
        assertThrows(IllegalArgumentException.class, doc::finish);
        assertThrows(IllegalStateException.class, doc::finish);
    }

    @Test void limitsEntriesAndCombinedTitleLengthIndependently() throws IOException {
        var shortTitles = new PdfDocument(new ByteArrayOutputStream(), null);
        for (int i = 0; i < 100_000; i++) shortTitles.bookmark(0, "A", 1);
        assertThrows(IllegalArgumentException.class, () -> shortTitles.bookmark(0, "B", 1));
        shortTitles.abort();
        assertThrows(IllegalStateException.class, () -> shortTitles.bookmark(0, "Late", 1));

        var longTitles = new PdfDocument(new ByteArrayOutputStream(), null);
        String title = "x".repeat(256);
        for (int i = 0; i < 16_384; i++) longTitles.bookmark(0, title, 1);
        assertThrows(IllegalArgumentException.class, () -> longTitles.bookmark(0, "B", 1));
        longTitles.abort();
    }
}
