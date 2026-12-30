// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.*;

/**
 * Run with the previous JAR first, then with the candidate on the same JDK and host.
 * java -cp "$before" tools/compatibility/CheckReadCompatibility.java record baseline.tsv dir...
 * java -cp "$after"  tools/compatibility/CheckReadCompatibility.java verify baseline.tsv dir...
 * java -cp "$after"  tools/compatibility/CheckReadCompatibility.java nop small-document.afp ...
 * Use local, authorized .afp files in each directory. Duplicate files count once.
 * Each successful probe must still yield the same digest, even for empty output.
 * A dash means a rejected probe, e.g. reading a document as a standalone image.
 * New successes are reported separately. Keep the digests private.
 */
public final class CheckReadCompatibility {
    @FunctionalInterface
    private interface Probe { void run(InputStream input, DataOutputStream output) throws IOException; }

    private static final Charset IBM500 = Charset.forName("IBM500");

    private static Map<String,Probe> probes() {
        var probes = new LinkedHashMap<String,Probe>();
        probes.put("input", (in,out) -> in.transferTo(out));
        probes.put("fields", (in,out) -> {
            for (StructuredField f; (f = StructuredField.read(in)) != null; ) f.write(out);
        });
        probes.put("events", (in,out) -> new AfpParser().parse(in, new AfpListener() {
            private void marker(int value) {
                try { out.writeByte(value); }
                catch (IOException e) { throw new UncheckedIOException(e); }
            }
            @Override public void beginDocument() { marker(1); }
            @Override public void endDocument() { marker(2); }
            @Override public void beginPageGroup() { marker(3); }
            @Override public void endPageGroup() { marker(4); }
            @Override public void beginPage() { marker(5); }
            @Override public void endPage() { marker(6); }
            @Override public void field(StructuredField field) {
                try { field.write(out); }
                catch (IOException e) { throw new UncheckedIOException(e); }
            }
        }));
        // Diagnostic font mappings keep the comparison reproducible. They do not prove font fidelity.
        byte[] table = new byte[256];
        for (int i = 0; i < table.length; i++) table[i] = (byte)i;
        var codePage = new String(table, IBM500);
        var font = font(codePage, 12);
        var big5 = new FontResource("Monospaced", Charset.forName("Big5"), 10, Map.of());
        var mapped = new AfpPageReader(font, Map.of(), Map.of(
                "X1GT12", big5, "X1M40T", big5, "C0H200B0/T1V10500", font,
                "C0H20000/T1V10500", font(codePage, 10),
                "C0H200H0/T1V10500", font(codePage, 18)));
        probes.put("svg", (in,out) -> mapped.read(in, renderer(out), AfpResourceLibrary.EMPTY, 0.4));
        var preview = new PreviewReader(codePage, 12, 7.2);
        probes.put("preview", (in,out) -> preview.read(in, renderer(out)));
        probes.put("index", (in,out) -> {
            var index = PreviewIndex.read(in, new PreviewIndex.Fonts() {
                @Override public void register(String alias, byte[] sfnt) {}
                @Override public double measure(String alias, double size, String text) {
                    return size * 0.6 * text.codePointCount(0, text.length());
                }
            });
            for (int i = 0; i < index.count(); i++) {
                out.writeInt(index.page(i).start());
                out.writeInt(index.page(i).length());
            }
        });
        // Force resource interpretation. An empty stream probes acceptance, not placement.
        probes.put("library", (in,out) -> {
            var library = AfpResourceLibrary.read(in);
            new AfpPageReader().read(InputStream.nullInputStream(), renderer(out), library);
        });
        probes.put("image", (in,out) -> pixels(new AfpPageReader().readImage(in), out));
        probes.put("bilevel", (in,out) -> pixels(new AfpPageReader().recoverBilevelImage(in), out));
        return probes;
    }

    private static FontResource font(String codePage, double size) {
        var widths = new HashMap<Integer,Double>();
        codePage.codePoints().forEach(cp -> widths.put(cp, 0.6 * size));
        return new FontResource("Monospaced", IBM500, size, widths);
    }

    private static PageRenderer renderer(OutputStream output) {
        return page -> {
            var writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
            new SvgRenderer(writer).render(page);
            writer.flush();
        };
    }

    private static void pixels(PageModel.Image image, DataOutputStream output) throws IOException {
        output.writeInt(image.pixelWidth());
        output.writeInt(image.pixelHeight());
        int size = Math.multiplyExact(image.pixelWidth(), image.pixelHeight());
        for (int i = 0; i < size; i++) output.writeInt(image.pixel(i));
    }

    private static String digest(Path file, Probe probe) throws Exception {
        try (var in = new BufferedInputStream(Files.newInputStream(file))) {
            return digest(in, probe);
        }
    }

    private static String digest(InputStream in, Probe probe) throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        var digest = new DigestOutputStream(OutputStream.nullOutputStream(), hash);
        try (var out = new DataOutputStream(new BufferedOutputStream(digest))) {
            try { probe.run(in, out); }
            catch (IOException unsupported) { return "-"; }
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    // Test only small, well-formed project fixtures. Re-rendering at every gap is quadratic.
    private static void checkNops(String[] args) throws Exception {
        var svg = probes().get("svg");
        var field = new ByteArrayOutputStream();
        new StructuredField(0xd3eeee, 0, 0, new byte[]{77, 90, 8, 2}).write(field);
        byte[] nop = field.toByteArray();
        int total = 0;
        for (int i = 1; i < args.length; i++) {
            byte[] data;
            try (var input = Files.newInputStream(Path.of(args[i]))) {
                data = input.readNBytes(1_048_577);
            }
            if (data.length > 1_048_576) throw new IOException("Fixture exceeds 1 MiB");
            String expected = digest(new ByteArrayInputStream(data), svg);
            if (expected.equals("-")) throw new AssertionError("Unreadable original at argument " + i);
            int depth = 0, gaps = 0;
            var input = new ByteArrayInputStream(data);
            for (StructuredField f; (f = StructuredField.read(input)) != null; ) {
                switch (f.identifier() >>> 8) {
                    case 0xd3a8 -> depth++;
                    case 0xd3a9 -> depth--;
                }
                if (depth < 0) throw new IOException("Unexpected end in fixture");
                if (depth == 0) continue;
                if (++gaps > 1000) throw new IOException("Fixture exceeds 1000 positions");
                int offset = data.length - input.available();
                var variant = new SequenceInputStream(Collections.enumeration(List.of(
                        new ByteArrayInputStream(data, 0, offset), new ByteArrayInputStream(nop),
                        new ByteArrayInputStream(data, offset, input.available()))));
                if (!expected.equals(digest(variant, svg)))
                    throw new AssertionError("NOP changed SVG at argument " + i + ", offset " + offset);
            }
            if (depth != 0 || gaps == 0) throw new IOException("Incomplete or empty fixture");
            total += gaps;
        }
        System.out.printf("%d inputs, %d NOP positions, identical SVG%n", args.length - 1, total);
    }

    public static void main(String[] args) throws Exception {
        if (args.length >= 2 && args[0].equals("nop")) {
            checkNops(args);
            return;
        }
        if (args.length < 3 || !(args[0].equals("record") || args[0].equals("verify")))
            throw new IllegalArgumentException("Expected record|verify report.tsv directory... or nop file...");
        var report = Path.of(args[1]);
        var probes = probes();
        var rows = new TreeMap<String,String[]>();
        for (int i = 2; i < args.length; i++) {
            try (var files = Files.newDirectoryStream(Path.of(args[i]), "*.afp")) {
                for (Path file : files) {
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                    var results = new String[probes.size()];
                    int col = 0;
                    for (var probe : probes.values()) results[col++] = digest(file, probe);
                    if (results[0].equals("-")) throw new IOException("Cannot read input");
                    if (!results[1].equals("-") && !results[1].equals(results[0]))
                        throw new AssertionError("Reader changed the field stream " + results[0]);
                    rows.put(results[0], results);
                }
            }
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("No .afp inputs");
        var names = probes.keySet().toArray(String[]::new);
        var header = String.join("\t", names);
        if (args[0].equals("record")) {
            try (var writer = Files.newBufferedWriter(report, StandardOpenOption.CREATE_NEW)) {
                writer.write(header + "\n");
                for (var row : rows.values()) writer.write(String.join("\t", row) + "\n");
            }
        } else {
            var matched = new HashSet<String>();
            int unchanged = 0, gains = 0;
            try (var reader = Files.newBufferedReader(report)) {
                if (!header.equals(reader.readLine())) throw new IOException("Different probes");
                for (String line; (line = reader.readLine()) != null; ) {
                    var before = line.split("\t", -1);
                    var after = rows.get(before[0]);
                    if (after == null || before.length != names.length || !matched.add(before[0]))
                        throw new IOException("Changed input set or invalid report");
                    for (int j = 1; j < names.length; j++) {
                        if (before[j].equals("-")) {
                            if (!after[j].equals("-")) gains++;
                        } else if (before[j].equals(after[j])) unchanged++;
                        else throw new AssertionError(names[j] + " lost or changed for " + before[0]);
                    }
                }
            }
            if (matched.size() != rows.size()) throw new IOException("Unrecorded inputs");
            System.out.printf("Preserved %d successful checks, gained %d%n", unchanged, gains);
        }
        var counts = new StringJoiner(" ");
        for (int j = 0; j < names.length; j++) {
            int accepted = 0;
            for (var row : rows.values()) if (!row[j].equals("-")) accepted++;
            counts.add(names[j] + "=" + accepted);
        }
        System.out.println(counts);
    }
}
