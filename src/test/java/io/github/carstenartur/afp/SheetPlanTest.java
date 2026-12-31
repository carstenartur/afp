package io.github.carstenartur.afp;

import static io.github.carstenartur.document.print.SheetPlan.Sides.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.print.SheetPlan;
import io.github.carstenartur.document.print.SheetPlan.Media;
import io.github.carstenartur.document.print.SheetPlan.Sheet;
import java.io.*;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SheetPlanTest {
    private static final String NAME = "c1c2c3c4c5c6c7c8";
    private static final String PAIR = "000100020001000300040001";
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();

    private void field(int id, String body) throws IOException {
        new StructuredField(id, 0, 0, HexFormat.of().parseHex(body)).write(data);
    }

    private void map(String counts, String controls) throws IOException {
        field(0xd3a8cc, NAME);
        field(0xd3a288, counts);
        field(0xd3a788, controls);
        field(0xd3a9cc, NAME);
    }

    private void page() throws IOException {
        field(0xd3a8af, NAME);
        field(0xd3a8c9, NAME);
        field(0xd3a6af, "000009600960000700000900000000");
        field(0xd3a9c9, NAME);
        field(0xd3a9af, NAME);
    }

    private InputStream job() { return new ByteArrayInputStream(data.toByteArray()); }

    @Test void neutralPlanRequiresSequentialPagesAndNeverPairsDifferentMedia() {
        var builder = new SheetPlan.Builder();
        var first = new Media(DUPLEX, 1, 2);
        var second = new Media(DUPLEX, 2, 1);
        builder.page(first);
        builder.page(second);
        builder.page(second);
        assertEquals(List.of(new Sheet(1, 0, DUPLEX, 1, 2), new Sheet(2, 3, DUPLEX, 2, 1)),
                builder.build().sheets());
        assertThrows(IllegalArgumentException.class, () -> new Sheet(1, 2, SIMPLEX, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new SheetPlan(List.of(new Sheet(2, 0, SIMPLEX, 0, 1))));
        assertThrows(IllegalArgumentException.class, () -> new Media(DUPLEX, 1, 0));
    }

    @Test void previewAndCsvAgreeAcrossStockChangesAndCopies() throws IOException {
        var builder = new SheetPlan.Builder();
        var media = new Media(DUPLEX, 4, 2);
        assertEquals(new SheetPlan.Position(1, false), builder.place(media, 595, 842));
        assertThrows(IllegalArgumentException.class, () -> builder.place(media, Double.NaN, 842));
        assertEquals(new SheetPlan.Position(2, false), builder.place(media, 612, 792));
        assertEquals(new SheetPlan.Position(2, true), builder.place(media, 612, 792));
        assertEquals(new SheetPlan.Position(3, false), builder.place(Media.DEFAULT, 612, 792));
        var plan = builder.build();
        var output = new StringBuilder();
        assertThrows(IllegalArgumentException.class, () -> plan.writeCsv(output, Set.of(5)));
        assertTrue(output.isEmpty());
        plan.writeCsv(output, Set.of(1, 3));
        assertEquals("""
                firstPhysicalSheet,front,back,sides,tray,copies,reverse,warning
                1,1,0,DUPLEX,4,2,BLANK,
                3,2,3,DUPLEX,4,2,PAGE,RECIPIENT_ON_BACK
                5,4,0,SIMPLEX,0,1,UNUSED,
                """, output.toString());
    }

    @Test void unknownAndKnownStockCannotShareASheet() {
        var builder = new SheetPlan.Builder();
        var media = new Media(TUMBLE, 2, 1);
        builder.place(media, 612, 792);
        builder.page(media);
        assertEquals(new SheetPlan.Position(3, false), builder.place(media, 612, 792));
        assertEquals(3, builder.build().physicalSheets());
    }

    @Test void mappedDuplexCopiesAndReinvocationForceFreshSheet() throws IOException {
        field(0xd3a8cd, NAME);
        map(PAIR, "01ffe002e109f402fc01");
        field(0xd3a9cd, NAME);
        field(0xd3a8a8, NAME);
        page();
        field(0xd3abcc, NAME);
        page();
        page();
        field(0xd3a9a8, NAME);
        var plan = AfpSheetPlanner.plan(job());
        assertEquals(List.of(new Sheet(1, 0, DUPLEX, 9, 2), new Sheet(2, 3, DUPLEX, 9, 2)), plan.sheets());
        assertEquals(4, plan.physicalSheets());
    }

    @Test void internalMapAndRecipientBoundariesAreExplicit() throws IOException {
        field(0xd3a8a8, NAME);
        page();
        map(PAIR, "01ffe102f403");
        for (int i=0; i<2; i++) {
            field(0xd3a8ad, NAME);
            page();
            field(0xd3a9ad, NAME);
        }
        field(0xd3a9a8, NAME);
        assertEquals(List.of(new Sheet(1, 0, SIMPLEX, 0, 1),
                new Sheet(2, 0, TUMBLE, 2, 2), new Sheet(3, 0, TUMBLE, 2, 2)),
                AfpSheetPlanner.plan(job()).sheets());
        var shared = AfpSheetPlanner.plan(job(), Media.DEFAULT, AfpSheetPlanner.Breaks.DOCUMENTS);
        assertEquals(List.of(new Sheet(1, 0, SIMPLEX, 0, 1), new Sheet(2, 3, TUMBLE, 2, 2)), shared.sheets());
        var output = new StringBuilder();
        shared.writeCsv(output, Set.of(2, 3));
        assertTrue(output.toString().contains("2,2,3,TUMBLE,2,2,PAGE,RECIPIENT_ON_BACK"));
    }

    @Test void rejectUnpairedDuplexMissingReferencesAndUnsupportedControls() throws IOException {
        for (String counts : List.of("000100020001", "000100020001000300030001",
                "000100020001000400050001", "000100020002000300040002")) {
            data.reset();
            field(0xd3a8a8, NAME);
            map(counts, "01fff402");
            page();
            field(0xd3a9a8, NAME);
            assertThrows(IOException.class, () -> AfpSheetPlanner.plan(job()));
        }
        for (String controls : List.of("01fff402fc02", "01fff402e101", "01ffe105f402",
                "01fff402f402", "01fff4", "01fff201f402")) {
            data.reset();
            field(0xd3a8a8, NAME);
            map(PAIR, controls);
            page();
            field(0xd3a9a8, NAME);
            assertThrows(IOException.class, () -> AfpSheetPlanner.plan(job()));
        }
    }

    @Test void callerCanSpecifyDefaultsButNeverPairDocuments() throws IOException {
        for (int i=0; i<2; i++) {
            field(0xd3a8a8, NAME);
            page();
            field(0xd3a9a8, NAME);
        }
        assertEquals(2, AfpSheetPlanner.plan(job(), new Media(DUPLEX, 3, 1),
                AfpSheetPlanner.Breaks.DOCUMENTS).physicalSheets());
        field(0xd3a8a8, NAME);
        field(0xd3abcc, NAME);
        page();
        field(0xd3a9a8, NAME);
        assertThrows(IOException.class, () -> AfpSheetPlanner.plan(job()));
    }
}
