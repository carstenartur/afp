// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.document.DocumentJob;
import java.io.IOException;
import java.util.List;

/** One pass per input. Retains only geometry and display fingerprints, never borrowed pages. */
public final class JobComparison {
    private JobComparison() {}
    public enum Kind { SAME, MOVED, INSERTED, REMOVED, CHANGED }
    /** One-based numbers. Zero means absent. Repeated images cannot identify a recipient. */
    public record Match(int left,int right,Kind kind,boolean ambiguous) {}
    public record Report(int dpi,List<Match> matches) {
        public Report { matches=List.copyOf(matches); }
        public boolean identical() { return matches.stream().allMatch(m->m.kind()==Kind.SAME); }
    }

    /** Preserve the original PPML API while sharing the aligner with other formats. */
    public static Report compare(DocumentJob.Source left,DocumentJob.Source right,int dpi) throws IOException {
        var result=io.github.carstenartur.document.analysis.JobComparison.compare(left,right,dpi);
        return new Report(dpi,result.matches().stream().map(m->
                new Match(m.left(),m.right(),Kind.valueOf(m.kind().name()),m.ambiguous())).toList());
    }
}
