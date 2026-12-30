// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.pdf.PdfDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpPreflightTest {
    @TempDir Path temp;
    private final AfpPageReader reader = new AfpPageReader(
            new FontResource("Monospaced", StandardCharsets.US_ASCII, 12, Map.of()));

    @Test void strictFindingsDoNotPreventRehearsal() throws IOException {
        var job = Files.write(temp.resolve("file"), AfpFixtures.textPage(List.of()));
        var check = AfpPreflight.check(job,reader,AfpResourceLibrary.EMPTY,
                out -> new PdfDocument(out,null),DocumentJob.Limits.DEFAULT);
        assertFalse(check.structure().valid());
        assertTrue(check.outputComplete());
        assertEquals(1,check.pages());
        assertFalse(check.ready());
    }

    @Test void identifiesFailingOutputPageWithoutPublishingItsText() throws IOException {
        var job = Files.write(temp.resolve("file"), AfpFixtures.textPage(List.of(
                new AfpFixtures.Line(10,40,"Customer123".getBytes(StandardCharsets.US_ASCII)))));
        var check = AfpPreflight.check(job,reader,AfpResourceLibrary.EMPTY,
                out -> new PdfDocument(out,null),DocumentJob.Limits.DEFAULT);
        assertFalse(check.ready());
        assertEquals(1,check.blocker().page());
        assertEquals(0xd3a9af,check.blocker().field());
        assertEquals(Files.size(job)-18,check.blocker().offset());
        assertEquals("OUTPUT_FONT",check.blocker().code());
        assertFalse(check.json().contains("Customer123"));
        var rejected = AfpPreflight.check(job,reader,AfpResourceLibrary.EMPTY,
                out -> page -> { throw new IOException("Customer123"); },DocumentJob.Limits.DEFAULT);
        assertEquals("OUTPUT",rejected.blocker().code());
        assertFalse(rejected.json().contains("Customer123"));
    }
}
