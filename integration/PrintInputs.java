// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.StructuredField;
import io.github.carstenartur.document.analysis.JobComparison;
import io.github.carstenartur.document.analysis.PrintInput;
import io.github.carstenartur.document.analysis.PrintTool;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HexFormat;
import java.util.List;

/** Run with java -cp "$CP" integration/PrintInputs.java using the AFP and PS providers. */
public final class PrintInputs {
    private static final String BLACK = "12 45 36 18 rectfill showpage\n";
    private static final String CYAN = "0 1 1 setrgbcolor 0 0 36 72 rectfill showpage\n";
    private static final String RED = "1 0 0 setrgbcolor 18 40 3 2 rectfill showpage\n";
    private static final String BASE = "showpage\n" + BLACK + CYAN + RED;
    private static final String SHIFTED = BASE.replace("18 40", "19 40");

    private static void field(ByteArrayOutputStream out, int id, String hex) throws IOException {
        new StructuredField(id, 0, 0, HexFormat.of().parseHex(hex.replace(" ", ""))).write(out);
    }

    // Original PTOCA fixtures. The 72 x 72 pt descriptor uses one unit per point.
    // The top edge of each AFP rule is measured from the top of the page.
    private static byte[] afpJob() throws IOException {
        var out = new ByteArrayOutputStream();
        field(out, 0xd3a8a8, "");
        for (String rule : List.of("",
                "000000 04c7 000c 04d3 0009 07e4 0024 0012 00",
                "00ffff 04c7 0000 04d3 0000 07e4 0024 0048 00",
                "ff0000 04c7 0012 04d3 001e 07e4 0003 0002 00")) {
            field(out, 0xd3a8af, "");
            field(out, 0xd3a8c9, "");
            field(out, 0xd3a6af, "0000 02d0 02d0 000048 000048 000000");
            field(out, 0xd3a9c9, "");
            if (!rule.isEmpty()) {
                field(out, 0xd3a89b, "");
                field(out, 0xd3ee9b, "2bd3 0f81 0001 0000 0000 0808 0800 " + rule);
                field(out, 0xd3a99b, "");
            }
            field(out, 0xd3a9af, "");
        }
        field(out, 0xd3a9a8, "");
        return out.toByteArray();
    }

    private static ByteArrayInputStream psJob(String source) {
        return new ByteArrayInputStream(source.getBytes(StandardCharsets.US_ASCII));
    }

    private static void compare(String program, JobComparison.Kind expected) throws IOException {
        var left = PrintInput.require("afp").source(new ByteArrayInputStream(afpJob()), 612, 792);
        var right = PrintInput.require("ps").source(psJob(program), 72, 72);
        var report = JobComparison.compare(left, right, 72);
        var changes = report.matches().stream().map(JobComparison.Match::kind)
                .filter(kind -> kind != JobComparison.Kind.SAME).toList();
        if (expected == JobComparison.Kind.SAME ? !report.identical() : !changes.equals(List.of(expected)))
            throw new AssertionError(report);
    }

    private static String manifest(String format,java.nio.file.Path file) throws IOException {
        var report=new ByteArrayOutputStream();
        int code=PrintTool.run(new String[]{"manifest",format,file.toString(),"--width","72","--height","72",
                "--ignore","18,30,4,2"},report);
        String json=report.toString(StandardCharsets.UTF_8);
        if (code!=0 || !json.contains("\"sha256\":[") || !json.contains("\"format\":\""+format+"\""))
            throw new AssertionError("Invalid manifest");
        return json.substring(json.indexOf("\"sha256\":"));
    }

    public static void main(String[] args) throws IOException {
        var afp = PrintInput.require("afp").analyze(new ByteArrayInputStream(afpJob()), 612, 792, 72, false);
        var ps = PrintInput.require("ps").analyze(psJob(BASE), 72, 72, 72, false);
        int[] marked = {0, 648, 2592, 6};
        if (afp.pages().size() != marked.length || ps.pages().size() != marked.length)
            throw new AssertionError("Wrong page count");
        for (int i = 0; i < marked.length; i++) {
            var coverage = afp.pages().get(i).coverage();
            if (coverage.marked() != marked[i] / 5184.0 || !coverage.equals(ps.pages().get(i).coverage()))
                throw new AssertionError("Unexpected coverage on page " + (i + 1));
        }
        compare(BASE, JobComparison.Kind.SAME);
        compare(SHIFTED, JobComparison.Kind.CHANGED);
        compare(BASE + BLACK, JobComparison.Kind.INSERTED);
        compare(BASE.replace(CYAN, ""), JobComparison.Kind.REMOVED);
        compare(BASE.replace(CYAN + RED, RED + CYAN), JobComparison.Kind.MOVED);

        var directory = Files.createTempDirectory("print-inputs-");
        var a = directory.resolve("job.afp");
        var b = directory.resolve("shift.ps");
        var profile = directory.resolve("check.properties");
        try {
            Files.write(a, afpJob());
            Files.writeString(b, SHIFTED, StandardCharsets.US_ASCII);
            var report = new ByteArrayOutputStream();
            int code = PrintTool.run(new String[]{"compare", "afp", a.toString(), "ps", b.toString(),
                    "--width", "72", "--height", "72", "--dpi", "72"}, report);
            if (code != 1 || !report.toString(StandardCharsets.UTF_8).contains("\"kind\":\"CHANGED\""))
                throw new AssertionError("Expected a visible change in the CLI report");
            if (!manifest("afp",a).equals(manifest("ps",b)))
                throw new AssertionError("Masked fingerprints should agree across providers");
            Files.writeString(profile,"blank=reject\nmaxInkPercent=150\n");
            for (String provider:List.of("afp","ps")) {
                var job=provider.equals("afp") ? a : b;
                report.reset();
                code=PrintTool.run(new String[]{"review",provider,job.toString(),"--profile",profile.toString(),
                        "--width","72","--height","72"},report);
                String json=report.toString(StandardCharsets.UTF_8);
                if (code!=1 || !json.contains("\"BLANK\"") || !json.contains("\"INK_LIMIT\"")
                        || !json.contains("\"candidates\":1") || !json.contains("\"forms\":"))
                    throw new AssertionError(json);
                report.reset();
                if (PrintTool.run(new String[]{"inspect",provider,job.toString()},report)!=0 || report.size()==0)
                    throw new AssertionError("Missing resource inventory");
            }
        } finally {
            Files.deleteIfExists(profile);
            Files.deleteIfExists(a);
            Files.deleteIfExists(b);
            Files.deleteIfExists(directory);
        }
        System.out.println("AFP and PS passed coverage, page alignment and CLI checks.");
    }
}
