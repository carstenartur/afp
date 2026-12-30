// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpScanner;
import io.github.carstenartur.afp.StructuredField;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Execute the complete Java classes extracted from the guides by tools/check-docs.py. */
public class CheckExamples {
    private static final Charset IBM500 = Charset.forName("IBM500");

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("font.ttf collection.ttc");
        Path work = Files.createTempDirectory("afp-doc-examples-");
        try {
            Path data = work.resolve("fixtures");
            MakeCookbookJob.main(new String[]{data.toString()});
            Path job = data.resolve("job.afp");
            require(CountPages.count(job) == 3, "CountPages");
            try (var input = Files.newInputStream(job)) {
                require(CheckPrintFile.check(input), "CheckPrintFile");
            }
            try (var input = Files.newInputStream(job)) {
                require(CountNotes.count(input) == 1, "CountNotes");
            }
            try (var input = Files.newInputStream(job)) {
                require(CountTags.count(input, IBM500) == 2, "CountTags");
            }
            try (var input = Files.newInputStream(job);
                 var config = Files.newInputStream(Path.of("target/doc-examples/archive.properties"))) {
                var issues = new ArrayList<AfpScanner.Diagnostic>();
                long contracts = CountContracts.count(input, config, issues::add);
                require(contracts == 1 && issues.isEmpty(), "CountContracts");
            }

            var image = StandaloneImageExample.decode(data.resolve("image.afp"));
            require(image.hasCmyk() && image.ink(0) == 0x40802060, "StandaloneImageExample");
            checkExternalResources(data);

            // Exercise the configured readers. Glyph shaping has its own native tests.
            var readers = List.of(Readers.japanese(Path.of(args[0]), Path.of(args[1])),
                    ComplexText.japanese(), FontInstance.reader());
            for (var reader : readers) {
                try (var input = Files.newInputStream(job)) {
                    int[] pages = {0};
                    reader.read(input, page -> pages[0]++);
                    require(pages[0] == 3, "Configured page reader");
                }
            }
            System.out.println("Ran 10 Java guide examples with the documented archive profile");
        } finally {
            try (var paths = Files.walk(work)) {
                for (var file : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    /** Exercise both supplied streams by inserting two segment references on every page. */
    private static void checkExternalResources(Path data) throws IOException {
        Path group = data.resolve("group.afp");
        Path segment = data.resolve("segment.afp");
        Path references = data.resolve("references.afp");
        byte[] image = Files.readAllBytes(data.resolve("image.afp"));
        byte[] first = "SEGMENT1".getBytes(IBM500);
        byte[] second = "SEGMENT2".getBytes(IBM500);
        byte[] name = "RESGROUP".getBytes(IBM500);
        try (var out = Files.newOutputStream(group)) {
            field(out, 0xd3a8c6, name);
            segment(out, first, image);
            field(out, 0xd3a9c6, name);
        }
        try (var out = Files.newOutputStream(segment)) {
            segment(out, second, image);
        }
        try (var input = Files.newInputStream(data.resolve("job.afp"));
             var out = Files.newOutputStream(references)) {
            for (StructuredField f; (f = StructuredField.read(input)) != null; ) {
                if (f.identifier() == 0xd3a9af) {
                    field(out, 0xd3af5f, Arrays.copyOf(first, 14));
                    field(out, 0xd3af5f, Arrays.copyOf(second, 14));
                }
                f.write(out);
            }
        }
        var counts = new ArrayList<Integer>();
        ExternalResources.render(references, group, segment, page -> counts.add(page.marks().size()));
        require(counts.equals(List.of(3, 3, 3)), "ExternalResources");
    }

    private static void segment(OutputStream out, byte[] name, byte[] image) throws IOException {
        field(out, 0xd3a85f, name);
        out.write(image);
        field(out, 0xd3a95f, name);
    }

    private static void field(OutputStream out, int id, byte[] body) throws IOException {
        new StructuredField(id, 0, 0, body).write(out);
    }

    private static void require(boolean value, String example) {
        if (!value) throw new AssertionError(example + " returned an unexpected result");
    }
}
