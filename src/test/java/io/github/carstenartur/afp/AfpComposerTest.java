// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.analysis.JobComparison;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AfpComposerTest {
    @TempDir Path temp;
    private static final Charset CP=Charset.forName("IBM500");

    @Test void nativeTextRecipientsAndDocumentCoreRasterRoundTrip() throws IOException {
        var nativeJob=temp.resolve("job.afp");
        AfpComposer.create(nativeJob,"LETTERS",j -> {
            for (int i=1;i<=2;i++) j.beginGroup("MAIL"+i).tag("Route","R"+i)
                    .page(180,144).text(12,26,"Grüße "+i).rule(12,31,100,1).endPage().endGroup();
        });
        var recipients=AfpGroups.scan(nativeJob,CP,Set.of("TLE:Route"),List.of());
        assertEquals("R2",recipients.getLast().attributes().get("TLE:Route"));
        var reader=new AfpPageReader(new FontResource("Monospaced",CP,10,Map.of()));
        var proof=temp.resolve("proof.afp");
        try (var in=Files.newInputStream(nativeJob)) {
            AfpComposer.raster(proof,"PROOF",reader.source(in),96);
        }
        try (var left=Files.newInputStream(nativeJob);var right=Files.newInputStream(proof)) {
            var report=JobComparison.compare(reader.source(left),new AfpPageReader().source(right),96);
            assertEquals(2,report.matches().size());
            assertTrue(report.identical(),report::toString);
        }
        assertEquals(1,AfpReprint.open(proof).documents().size());
        AfpReprint.open(nativeJob).group(2).write(temp.resolve("recipient"));
    }

    @Test void rejectBadStateUnencodableTextAndInvalidGeometry() {
        var out=temp.resolve("out");
        assertThrows(IOException.class,()->AfpComposer.create(out,"DOC",c->c.beginGroup("X").endGroup()));
        assertThrows(IOException.class,()->AfpComposer.create(out,"DOC",c->c.page(72,72)));
        assertThrows(IOException.class,()->AfpComposer.create(out,"DOC",c->c.page(72,72).text(0,0,"中")));
        assertThrows(IOException.class,()->AfpComposer.create(out,"DOC",c->c.page(72,72).rule(60,4,50,1)));
        assertThrows(IOException.class,()->AfpComposer.create(out,"DOC",c->c.page(Double.NaN,72)));
        assertFalse(Files.exists(out));
    }
}
