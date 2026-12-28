import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.StructuredField;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import java.util.Map;

/** Render a synthetic example or a file with self-contained resources. */
public class RenderAfp {
    private static final Charset EBCDIC = Charset.forName("IBM500");

    public static void main(String[] args) throws IOException {
        if (args.length == 2 && "--write-sample".equals(args[0])) {
            Files.write(Path.of(args[1]), sample(), StandardOpenOption.CREATE_NEW);
            return;
        }
        if (args.length > 1) throw new IllegalArgumentException("[input.afp] or --write-sample output.afp");
        boolean demo = args.length == 0;
        var reader = demo
                ? new AfpPageReader(new FontResource("SansSerif", EBCDIC, 18, Map.of()))
                : new AfpPageReader();
        var directory = Files.createTempDirectory(Path.of("."), "afp-pages-");
        System.out.println(directory.toAbsolutePath());
        int[] page = {0};
        try (var input = demo ? new ByteArrayInputStream(sample()) : Files.newInputStream(Path.of(args[0]))) {
            reader.read(input, model -> {
                var file = directory.resolve("page-" + (++page[0]) + ".svg");
                try (var out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW)) {
                    new SvgRenderer(out).render(model);
                }
            });
        }
        System.out.println("Pages rendered = " + page[0]);
    }

    // Minimal structural fixture for this reader. No printer-specific resources.
    private static byte[] sample() throws IOException {
        var stream = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a8, 0xd3a8af, 0xd3a8c9}) field(stream, id, new byte[0]);
        field(stream, 0xd3a6af, HexFormat.of().parseHex("00000bb80bb80009f6000ce4000000"));
        for (int id : new int[]{0xd3a9c9, 0xd3a89b}) field(stream, id, new byte[0]);
        var text = "Hello, AFP!".getBytes(EBCDIC);
        var ptx = new ByteArrayOutputStream();
        ptx.writeBytes(HexFormat.of().parseHex("2bd304c7009604d3012c"));
        ptx.write(text.length + 2);
        ptx.write(0xda);
        ptx.writeBytes(text);
        field(stream, 0xd3ee9b, ptx.toByteArray());
        for (int id : new int[]{0xd3a99b, 0xd3a9af, 0xd3a9a8}) field(stream, id, new byte[0]);
        return stream.toByteArray();
    }

    private static void field(ByteArrayOutputStream out, int id, byte[] body) throws IOException {
        new StructuredField(id, 0, 0, body).write(out);
    }
}
