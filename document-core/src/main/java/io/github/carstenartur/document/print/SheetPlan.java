package io.github.carstenartur.document.print;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Uncollated, one-up output in source order. Copies are counts, never expanded lists.
 * Page numbers start at one. A back of zero means no back on a simplex sheet and
 * an explicit blank back on a duplex sheet. Tray zero requests the device default.
 */
public record SheetPlan(List<Sheet> sheets) {
    public enum Sides { SIMPLEX, DUPLEX, TUMBLE }

    public record Media(Sides sides, int tray, int copies) {
        public static final Media DEFAULT = new Media(Sides.SIMPLEX, 0, 1);
        public Media {
            Objects.requireNonNull(sides);
            if (tray < 0 || copies < 1) throw new IllegalArgumentException("Invalid tray or copy count");
        }
    }

    public record Sheet(int front, int back, Sides sides, int tray, int copies) {
        public Sheet {
            new Media(sides, tray, copies);
            if (front < 1 || back < 0 || back != 0 && (sides == Sides.SIMPLEX || back != front + 1))
                throw new IllegalArgumentException("Invalid sheet sides");
        }
    }

    public SheetPlan {
        sheets = List.copyOf(sheets);
        int page = 1;
        for (var sheet : sheets) {
            if (sheet.front != page) throw new IllegalArgumentException("Non-sequential sheet plan");
            page += sheet.back == 0 ? 1 : 2;
        }
    }

    public long physicalSheets() {
        long count = 0;
        for (var sheet : sheets) count += sheet.copies;
        return count;
    }

    public int pages() {
        if (sheets.isEmpty()) return 0;
        var last = sheets.getLast();
        return Math.max(last.front, last.back);
    }

    /** Hold only one open front while collecting sheet descriptors, never page content. */
    public static final class Builder {
        private final List<Sheet> sheets = new ArrayList<>();
        private Media pending;
        private int pages;

        public void page(Media media) {
            Objects.requireNonNull(media);
            if (media.equals(pending)) {
                sheets.add(new Sheet(pages, pages + 1, media.sides, media.tray, media.copies));
                pages++;
                pending = null;
            } else {
                eject();
                pages++;
                pending = media;
                if (media.sides == Sides.SIMPLEX) eject();
            }
        }

        /** Start the next page on a fresh sheet, including at a recipient boundary. */
        public void eject() {
            if (pending == null) return;
            sheets.add(new Sheet(pages, 0, pending.sides, pending.tray, pending.copies));
            pending = null;
        }

        public SheetPlan build() {
            eject();
            return new SheetPlan(sheets);
        }
    }
}
