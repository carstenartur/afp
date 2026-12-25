package io.github.carstenartur.afp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ExternalAfpProbeTest {
    @Test void inspectExternalDocument() throws IOException {
        String source = System.getProperty("afp.external.file");
        assumeTrue(source != null && !source.isBlank());
        Path file = Path.of(source);
        if (Files.size(file) > 64L * 1024 * 1024) throw new IOException("Probe file too large");
        var fields = new java.util.TreeMap<Integer, Integer>();
        try (var input = Files.newInputStream(file)) {
            StructuredField field;
            while ((field = StructuredField.read(input)) != null) {
                fields.merge(field.identifier(), 1, Integer::sum);
                if (Boolean.getBoolean("afp.external.generatedDiagnostics")
                        && (field.identifier() == 0xd3ab8a || field.identifier() == 0xd3b19b))
                    System.out.printf(java.util.Locale.ROOT, "AFP descriptor=%06x hex=%s%n",
                            field.identifier(), java.util.HexFormat.of().formatHex(field.body()));
            }
        }
        fields.forEach((id, count) -> System.out.printf(java.util.Locale.ROOT,
                "AFP field=%06x count=%d%n", id, count));
        int[] pages = {0};
        try (var input = Files.newInputStream(file)) {
            AfpPageReader reader = new AfpPageReader();
            if (Boolean.getBoolean("afp.external.diagnosticFonts")) {
                var charset = java.nio.charset.Charset.forName("IBM500");
                var first = new io.github.carstenartur.afp.model.FontResource("SansSerif", charset, 12, java.util.Map.of());
                var second = new io.github.carstenartur.afp.model.FontResource("SansSerif", charset, 10, java.util.Map.of());
                reader = new AfpPageReader(first, java.util.Map.of(), java.util.Map.of(
                        "C0H200B0/T1V10500", first, "C0H20000/T1V10500", second));
                System.out.println("AFP diagnostic substitute fonts and unverified code page; not conformance evidence");
            }
            reader.read(input, page -> pages[0]++);
            System.out.println("AFP semantic status=accepted pages=" + pages[0]);
        } catch (IOException e) {
            System.out.println("AFP semantic status=rejected pages=" + pages[0]
                    + " exception=" + e.getClass().getSimpleName());
            throw e;
        }
    }
}
