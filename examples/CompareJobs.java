// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpComparison;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.document.desktop.PageComparison;
import java.io.IOException;
import java.nio.file.Path;

/** A difference is a result. Only a failed comparison throws. */
public class CompareJobs {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("before.afp after.afp");
        var report = AfpComparison.compare(Path.of(args[0]), Path.of(args[1]),
                new AfpPageReader(), PageComparison.Options.DEFAULT);
        System.out.printf("identical=%b pages=%d/%d changedPairs=%d fields=%s%n",
                report.identical(), report.leftPages(), report.rightPages(),
                report.changedPairs(), report.changedFields().stream().sorted().toList());
        for (var page : report.pages()) {
            var diff = page.difference();
            System.out.printf("page=%d sizeChanged=%b structureChanged=%b changedPixels=%d bounds=%s%n",
                    page.number(), diff.sizeChanged(), diff.structureChanged(),
                    diff.changedPixels(), diff.bounds());
        }
    }
}
