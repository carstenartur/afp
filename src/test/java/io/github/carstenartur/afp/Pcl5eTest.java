// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.*;
import io.github.carstenartur.document.pcl5e.Pcl5e;
import io.github.carstenartur.document.print.SheetPlan;
import io.github.carstenartur.document.print.SheetPlan.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class Pcl5eTest {
    private static Page sample(double x) {
        return new Page() {
            public double width() { return 612; }
            public double height() { return 792; }
            public void replay(Canvas canvas) {
                canvas.path(p -> {
                    p.move(x,72); p.line(x+72,72); p.line(x+72,144); p.line(x,144); p.close();
                },false,0xff000000,null,null);
            }
        };
    }

    private static byte[] encode(SheetPlan plan, int dpi, Page... pages) throws IOException {
        var out = new ByteArrayOutputStream();
        var target = new Pcl5e(out,plan,dpi,Map.of(7,4));
        DocumentJob.run(sink -> { for (var page : pages) sink.accept(page); },target,DocumentJob.Limits.DEFAULT);
        return out.toByteArray();
    }

    @Test void decodeTiffRowsAndCheckMediaAndBlankBack() throws IOException {
        var plan = new SheetPlan(List.of(new Sheet(1,0,Sides.DUPLEX,7,2)));
        for (int dpi : new int[]{300,600}) {
            byte[] data = encode(plan,dpi,sample(72));
            var text = new String(data,StandardCharsets.ISO_8859_1);
            assertTrue(text.contains("\033&l4H"));
            assertTrue(text.contains("\033&l1S"));
            assertTrue(text.contains("\033&l2X"));
            assertTrue(text.contains("\033*t"+dpi+"R"));
            assertTrue(text.endsWith("\f\033E"));
            int at = text.indexOf("\033*b2M") + 5;
            int width = dpi*8, count = 0, rows = 0;
            while (text.startsWith("\033*b",at)) {
                int w = text.indexOf('W',at+3);
                int n = Integer.parseInt(text.substring(at+3,w));
                at = w+1;
                int end = at+n;
                int bits = 0;
                while (at < end) {
                    int ctrl = data[at++];
                    assertNotEquals(-128,ctrl);
                    int length = Math.abs(ctrl)+1;
                    for (int i=0;i<length;i++) count += Integer.bitCount(data[at+(ctrl<0?0:i)]&255);
                    at += ctrl<0 ? 1 : length;
                    bits += 8*length;
                }
                assertEquals(end,at);
                assertEquals(width,bits);
                rows++;
            }
            assertEquals(11*dpi,rows);
            assertEquals(dpi*dpi,count);
            assertTrue(text.startsWith("\033*rC\f\f",at));
        }
    }

    @Test void inlineMapProducesTwoSeparateRecipientSheets(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws IOException {
        var job = new ByteArrayOutputStream();
        var name = new byte[8];
        new StructuredField(0xd3a8a8,0,0,name).write(job);
        new StructuredField(0xd3a8cc,0,0,name).write(job);
        new StructuredField(0xd3a288,0,0,HexFormat.of().parseHex("000100010001000200020001")).write(job);
        new StructuredField(0xd3a788,0,0,HexFormat.of().parseHex("01fff402")).write(job);
        new StructuredField(0xd3a9cc,0,0,name).write(job);
        byte[] page = AfpFixtures.textPage(List.of());
        for (int i=0;i<2;i++) {
            new StructuredField(0xd3a8ad,0,0,name).write(job);
            job.write(page,9,page.length-18);
            new StructuredField(0xd3a9ad,0,0,name).write(job);
        }
        new StructuredField(0xd3a9a8,0,0,name).write(job);
        var path = java.nio.file.Files.write(dir.resolve("duplex"),job.toByteArray());
        var out = new ByteArrayOutputStream();
        var usage = AfpPcl.write(path,new AfpPageReader(),out,300,Map.of());
        assertEquals(2,usage.pages());
        assertEquals(2,out.toString(StandardCharsets.ISO_8859_1).split("\f\f",-1).length-1);
    }

    @Test void refusesClippingUnmappedTraysAndPlanMismatch() {
        var one = new SheetPlan(List.of(new Sheet(1,0,Sides.SIMPLEX,0,1)));
        assertThrows(IOException.class, () -> encode(one,300,sample(0)));
        assertThrows(IOException.class, () -> encode(one,300));
        assertThrows(IOException.class, () -> encode(one,300,sample(72),sample(72)));
        var missing = new SheetPlan(List.of(new Sheet(1,0,Sides.TUMBLE,9,1)));
        assertThrows(IOException.class, () -> encode(missing,300,sample(72)));
    }
}
