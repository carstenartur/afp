// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Printable document ranges relative to the beginning of a stable input.
 * The index retains no page contents. Use a fresh reader per selected page
 * with the original file resources and current medium map invocation.
 */
public final class AfpPageIndex {
    public record Range(long offset, long length) {}
    public record Entry(Range documentStart, Range medium, Range page, double widthPt, double heightPt,
                        int document, int groupDepth) {}

    private final List<Entry> pages = new ArrayList<>();
    private final List<Range> resources = new ArrayList<>();

    private AfpPageIndex() {}
    public int size() { return pages.size(); }
    public Entry get(int index) { return pages.get(index); }
    public List<Range> resources() { return List.copyOf(resources); }

    /** Parse the physical structure once. The caller owns the stream. */
    public static AfpPageIndex read(InputStream input) throws IOException {
        var index = new AfpPageIndex();
        new AfpParser().parse(input, index.new Scanner());
        if (index.size() == 0) throw new IOException("No printable AFP pages");
        return index;
    }

    private final class Scanner implements AfpListener {
        private int depth, fields, document;
        private long offset, start = -1;
        private boolean library;
        private long groupStart, resourceBytes;
        private Range begin, medium;
        private PageGeometry geometry;

        @Override public void field(StructuredField field) {
            try { accept(field); }
            catch (IOException e) { throw new UncheckedIOException(e); }
        }

        private void accept(StructuredField field) throws IOException {
            long at = offset;
            offset += field.encodedLength();
            if (++fields > 4_000_000 || offset > 1_000_000_000L)
                throw new IOException("AFP page index limit");
            int id = field.identifier();
            if (id == 0xd3a8c6) {
                if (begin != null || library) throw new IOException("Unsupported resource scope");
                library = true;
                groupStart = at;
            }
            if (library) {
                if (id == 0xd3a8a8) throw new IOException("Document resource unsupported");
                if (id == 0xd3a9c6) {
                    resourceBytes += offset - groupStart;
                    if (resourceBytes > 64_000_000 || resources.size() >= 4096)
                        throw new IOException("Resource group limit");
                    resources.add(new Range(groupStart, offset - groupStart));
                    library = false;
                }
                return;
            }
            if (field.isNonPrinting()) return;
            if (field.flags() != 0) throw new IOException("Unsupported indexed field flags");
            switch (id) {
                case 0xd3a8a8 -> { begin = new Range(at, offset - at); document++; medium = null; }
                case 0xd3a9a8 -> begin = null;
                case 0xd3a8ad -> {
                    if (++depth > 64) throw new IOException("Page group nesting limit");
                }
                case 0xd3a9ad -> depth--;
                case 0xd3abcc -> medium = new Range(at, offset - at);
                case 0xd3a8af -> { start = at; geometry = null; }
                case 0xd3a6af -> {
                    if (start < 0 || geometry != null) throw new IOException("Unexpected page descriptor");
                    geometry = field.pageGeometry();
                }
                case 0xd3a9af -> {
                    if (geometry == null || start < 0 || begin == null) throw new IOException("Missing page descriptor");
                    if (pages.size() >= 100_000 || offset - start > 192_000_000)
                        throw new IOException("Indexed page limit");
                    pages.add(new Entry(begin, medium, new Range(start, offset - start),
                            geometry.width(), geometry.height(), document, depth));
                    start = -1;
                }
                default -> {
                    if (start < 0) throw new IOException("Unsupported inherited AFP control at byte " + at);
                }
            }
        }
    }
}
