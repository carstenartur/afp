// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpResourcesTest.fields;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.print.SheetPlan;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpMediumProofTest {
    private static final String NAME="c1c2c3c4c5c6c7c8", DUPLEX="c4e4d7d3c5e7f0f1";
    @TempDir Path temp;

    // Simplex is the implicit default. An explicit IMM selects two duplex copies from tray 9.
    private static byte[] library() throws IOException {
        return fields("d3a8c6"+NAME,"d3a8ce"+NAME+"00000a21fe00000000000000","d3a8cd"+NAME,
                "d3a8c4"+NAME,"d3b1af010a000000000000000000","d3a68800000960096000070000090000000000",
                "d3a9c4"+NAME,"d3a8cc"+NAME,"d3a288000100010000","d3a9cc"+NAME,
                "d3a8cc"+DUPLEX,"d3a288000100020001000300040001","d3a78801ffe002e109f402fc01",
                "d3a9cc"+DUPLEX,"d3a9cd"+NAME,"d3a9ce"+NAME,"d3a9c6"+NAME);
    }

    private Path document() throws IOException {
        Path path=temp.resolve("job.afp");
        try (var out=Files.newOutputStream(path)) {
            out.write(fields(AfpReprintTest.START,"d3abcc"+DUPLEX,"d3a8ad"+NAME));
            out.write(AfpReprintTest.page(1));
            out.write(AfpReprintTest.page(2));
            out.write(fields("d3a9ad","d3a9a8"));
        }
        return path;
    }

    @Test void externalFormIsEmbeddedAndInheritedSelectionSurvivesProof() throws IOException {
        var source=document();
        var library=AfpResourceLibrary.read(new ByteArrayInputStream(library()));
        var expected=List.of(new SheetPlan.Sheet(1,2,SheetPlan.Sides.DUPLEX,9,2));
        try (var in=Files.newInputStream(source)) {
            assertEquals(expected,AfpSheetPlanner.plan(in,library).sheets());
        }
        var job=AfpReprint.open(source,library);
        var output=temp.resolve("group.afp");
        job.group(1).write(output);
        try (var in=Files.newInputStream(output)) {
            var plan=AfpSheetPlanner.plan(in);
            assertEquals(expected,plan.sheets());
            assertEquals(2,plan.physicalSheets());
        }
        assertEquals(2,AfpReprint.verify(output,List.of(job.group(1)),new AfpPageReader(),96).pages());
        var embedded=AfpReprint.open(output);
        var second=temp.resolve("embedded.afp");
        embedded.group(1).write(second);
        assertEquals(-1,Files.mismatch(output,second));
    }

    @Test void neitherSideCanBeReissuedAlone() throws IOException {
        var job=AfpReprint.open(document(),AfpResourceLibrary.read(new ByteArrayInputStream(library())));
        for (int n:List.of(1,2)) {
            var target=temp.resolve("side-"+n+".afp");
            var failure=assertThrows(IOException.class,()->job.page(n).write(target));
            assertTrue(failure.getMessage().contains("sheet assignment"),failure::getMessage);
            assertFalse(Files.exists(target));
        }
    }

    @Test void missingAndDuplicateFormsFail() throws IOException {
        var source=document();
        try (var in=Files.newInputStream(source)) {
            assertThrows(IOException.class,()->AfpSheetPlanner.plan(in));
        }
        var duplicate=AfpResourceLibrary.read(new ByteArrayInputStream(library()),new ByteArrayInputStream(library()));
        try (var in=Files.newInputStream(source)) {
            assertThrows(IOException.class,()->AfpSheetPlanner.plan(in,duplicate));
        }
    }
}
