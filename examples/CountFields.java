// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.StructuredField;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;

/** Count physical fields without interpreting payloads or printing field values. */
public class CountFields {
    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("input.afp");
        var counts = new TreeMap<Integer, Long>();
        long offset = 0;
        try (var input = new BufferedInputStream(Files.newInputStream(Path.of(args[0])))) {
            for (StructuredField field; (field = StructuredField.read(input)) != null; ) {
                counts.merge(field.identifier(), 1L, Long::sum);
                offset += field.encodedLength();
            }
        } catch (IOException e) {
            throw new IOException("Unable to scan past byte offset " + offset, e);
        }
        counts.forEach((id, count) -> System.out.printf("%06X %d%n", id, count));
    }
}
