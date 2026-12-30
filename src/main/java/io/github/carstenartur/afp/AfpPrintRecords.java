// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.pdf.PdfRecord;
import io.github.carstenartur.document.pdf.PressPdf;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** One PDF/VT recipient per explicit outer AFP group. No private metadata by default. */
public final class AfpPrintRecords {
    private AfpPrintRecords() {}

    public static List<PdfRecord> from(List<AfpGroups.Group> groups) {
        return from(groups, Map.of());
    }

    /** Map selected TLE:name or NOP:name fields to registered PDF metadata names.
     * Each requested value must be present on each group. All other fields are omitted. */
    public static List<PdfRecord> from(List<AfpGroups.Group> groups, Map<String,String> names) {
        var fields = Map.copyOf(names);
        if (fields.size() > 128 || new HashSet<>(fields.values()).size() != fields.size())
            throw new IllegalArgumentException("Duplicate output name or too many metadata fields");
        if (groups.size() > 100_000) throw new IllegalArgumentException("Recipient limit exceeded");
        var result = new ArrayList<PdfRecord>(groups.size());
        for (var group : groups) {
            var data = new HashMap<String, String>();
            for (var entry : fields.entrySet()) {
                String value = group.attributes().get(entry.getKey());
                if (value == null)
                    throw new IllegalArgumentException("Required metadata missing at page " + group.firstPage());
                data.put(entry.getValue(), value);
            }
            result.add(new PdfRecord(group.document(), group.firstPage(), group.lastPage(), data));
        }
        return List.copyOf(result);
    }

    /** Re-check the indexed file while rendering. Discard output on any failure. */
    public static DocumentJob.Usage write(Path source, AfpPageReader reader, AfpResourceLibrary resources,
            AfpGroups.Selection selection, Map<String,String> names, PressPdf press, PressPdf.Settings settings,
            OutputStream output, byte[] font, long limit) throws IOException {
        var index = AfpGroups.index(source, selection);
        var pdf = press.vt1(output, font, settings, limit, from(index.groups(), names));
        try (var input = AfpGroups.open(source)) {
            return DocumentJob.run(sink -> {
                reader.source(input, resources, 0).emit(sink);
                index.verify(input);
            }, pdf, DocumentJob.Limits.DEFAULT);
        }
    }
}
