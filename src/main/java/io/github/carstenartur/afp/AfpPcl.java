// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.PageRenderer;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.print.Pcl5e;
import io.github.carstenartur.document.print.SheetPlan;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

/** Two-pass PCL conversion. Keep the output private until the same input was verified at EOF. */
public final class AfpPcl {
    private AfpPcl() {}

    public static DocumentJob.Usage write(Path source, AfpPageReader reader, OutputStream output,
                                          int dpi, Map<Integer,Integer> trays) throws IOException {
        SheetPlan plan;
        byte[] digest;
        try (var in = AfpGroups.open(source)) {
            plan = AfpSheetPlanner.plan(in);
            digest = in.getMessageDigest().digest();
        }
        var target = new Pcl5e(output,plan,dpi,trays);
        // Keep the original stream and grammar. Only the planner consumes the
        // physical controls in an internal medium map, never the ink renderer.
        class Physical {
            boolean document, internal;
            boolean deliver(StructuredField field) {
                switch (field.identifier()) {
                    case 0xd3a8a8 -> document = true;
                    case 0xd3a9a8 -> document = false;
                    case 0xd3a8cc -> { internal = document; return !internal; }
                    case 0xd3a9cc -> { boolean skip = internal; internal = false; return !skip; }
                    case 0xd3a288,0xd3a788,0xd3b1af,0xd3acaf -> { return !internal; }
                    default -> { }
                }
                return true;
            }
        }
        try (var input = AfpGroups.open(source)) {
            return DocumentJob.run(sink -> {
                reader.readTracked(input,PageRenderer.to(sink),AfpResourceLibrary.EMPTY,0,new Physical()::deliver);
                if (input.read()!=-1 || !Arrays.equals(digest,input.getMessageDigest().digest()))
                    throw new IOException("Input changed after sheet planning");
            },target,DocumentJob.Limits.DEFAULT);
        }
    }
}
