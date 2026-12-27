import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;

/** Local corpus probe. The arc sample has labels without font resources. */
public class ResourcePreview {
    public static void main(String[] args) throws IOException {
        var defaults = DocumentLimits.DEFAULT;
        var limits = new DocumentLimits(defaults.maxPixels(), defaults.maxEncodedBytes(),
                Integer.getInteger("afp.test.maxSegments", defaults.maxOutlineSegments()));
        var reader = new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()),
                Map.of(), Map.of(), limits);
        var library = AfpResourceLibrary.EMPTY;
        if (args.length==2) {
            try (var source = Files.newInputStream(Path.of(args[1]))) {
                library = AfpResourceLibrary.read(source);
            }
        }
        try (var input = Files.newInputStream(Path.of(args[0]));
             var writer = new OutputStreamWriter(System.out, StandardCharsets.UTF_8)) {
            reader.read(input, page -> new SvgRenderer(writer).render(page), library,
                    Double.parseDouble(System.getProperty("afp.gocaWidth","0")));
        }
    }
}
