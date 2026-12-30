// SPDX-License-Identifier: MIT
package io.github.carstenartur.document;

import io.github.carstenartur.document.analysis.*;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import io.github.carstenartur.document.structure.Structure;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnalysisTest {
    private static Page sample(String text, int color, int width) {
        return new Page() {
            public double width() { return width; }
            public double height() { return 100; }
            public Structure structure() { return Structure.mapped(List.of(text)); }
            public void replay(Canvas canvas) {
                canvas.path(p->{p.move(0,0);p.line(2,0);p.line(2,100);p.line(0,100);p.close();},
                        false,color,null,null);
            }
        };
    }

    @Test void boundedStripsHaveNoEffectOnMetrics() throws IOException {
        var job=new ArrayList<PrintJob.Side>();
        var input=sample("do not disclose",0xffff0000,4);
        var usage=JobAnalyzer.scan(sink->sink.accept(input),new DocumentJob.Limits(1,10000,0,16),4,100,job::add);
        assertEquals(1,usage.pages());
        var side=job.getFirst();
        assertEquals(1,side.resources().paths());
        assertEquals(.5,side.coverage().colored());
        assertEquals(.5,side.coverage().plates().get("Magenta"));
        assertEquals(JobAnalyzer.inspect(input,1,4,100,0).coverage(),side.coverage());
        assertThrows(IOException.class,()->JobAnalyzer.scan(sink->sink.accept(input),
                new DocumentJob.Limits(1,10000,0,12),4,100,job::add));
        var result=new PrintJob(job);
        var price=Estimate.price(result,2,new BigDecimal(".01"),new BigDecimal(".05"));
        assertEquals(2,price.color());
        assertEquals(price.areaCm2()/2,price.equivalentCm2().get("Magenta"),1e-8);
        for (var format:PrintReports.Format.values())
            assertFalse(PrintReports.analysis(result,72,price,format).contains("do not disclose"));
    }

    @Test void masksAreAppliedToPixelsOnly() throws IOException {
        DocumentJob.Source a=s->s.accept(sample("a",0xff000000,4));
        DocumentJob.Source b=s->s.accept(sample("b",0xffff0000,4));
        var ignore=List.of(new Box(0,0,2,100));
        assertFalse(JobComparison.compare(a,b,72).identical());
        assertTrue(JobComparison.compare(a,b,new JobComparison.Options(72,ignore,false,false)).identical());
        assertFalse(JobComparison.compare(a,b,new JobComparison.Options(72,ignore,true,false)).identical());
        assertFalse(JobComparison.compare(a,s->s.accept(sample("a",0xff000000,5)),72).identical());
    }

    @Test void invalidMetricsAndDangerousLabels() {
        assertThrows(IllegalArgumentException.class,()->new PrintJob.Coverage(PrintJob.Appearance.GRAY,0,1,Map.of(),"test"));
        var result=new PrintJob(List.of(new PrintJob.Side(1,100,100,
                new PrintJob.Resources(1,2,3,4,5,List.of("=1+1","</td><script>x()</script>")),
                new PrintJob.Coverage(PrintJob.Appearance.GRAY,.2,0,Map.of("Black",.2),"test"),
                50,60,List.of())));
        var price=Estimate.price(result,1,BigDecimal.ZERO,BigDecimal.ZERO);
        assertTrue(PrintReports.analysis(result,72,price,PrintReports.Format.CSV).contains("'=1+1"));
        assertFalse(PrintReports.analysis(result,72,price,PrintReports.Format.HTML).contains("<script>"));
        assertFalse(PrintReports.analysis(result,72,price,PrintReports.Format.JSON).contains("<script>"));
    }
}
