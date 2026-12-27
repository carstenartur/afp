import io.github.carstenartur.afp.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.afplib.io.AfpInputStream;

/** Opt-in compatibility probe. Only pass trusted local fixtures. */
class CompareFields {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) throw new IllegalArgumentException("Expected AFP paths");
        for (String arg : args) {
            Path path = Path.of(arg);
            if (Files.size(path) > 4_194_304) throw new IOException("Fixture exceeds 4 MiB");
            byte[] data = Files.readAllBytes(path);
            var ids = new ArrayList<Integer>();
            var other = new ArrayList<Integer>();
            boolean complete = false;
            var copy = new ByteArrayOutputStream();
            var stream = new ByteArrayInputStream(data);
            System.out.print(path.getFileName());
            try {
                for (StructuredField field; (field = StructuredField.read(stream)) != null; ) {
                    field.write(copy);
                    ids.add(field.identifier());
                }
                complete = true;
                System.out.print(" fields=" + ids.size() + " exact=" + Arrays.equals(data, copy.toByteArray()));
            } catch (IOException e) {
                System.out.print(" rawErrorAfter=" + ids.size());
            }
            try (var input = new AfpInputStream(new ByteArrayInputStream(data))) {
                for (var field = input.readStructuredField(); field != null; field = input.readStructuredField()) {
                    other.add(field.getId());
                }
                System.out.print(" afplib=" + other.size() + " idsMatch=" + (complete && ids.equals(other)));
            } catch (IOException | RuntimeException e) {
                System.out.print(" afplibErrorAfter=" + other.size());
            }
            try {
                new AfpParser().parse(new ByteArrayInputStream(data), new AfpListener() {});
                System.out.print(" document=accepted");
            } catch (IOException e) {
                System.out.print(" document=rejected");
            }
            int[] pages = {0};
            try {
                new AfpPageReader().read(new ByteArrayInputStream(data), page -> pages[0]++);
                System.out.println(" pages=" + pages[0]);
            } catch (IOException e) {
                System.out.println(" pageErrorAfter=" + pages[0]);
            }
        }
    }
}
