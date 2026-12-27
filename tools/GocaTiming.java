import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;

/** Small local diagnostic for the two pinned single-page GOCA fixtures. */
public class GocaTiming {
    public static void main(String[] args) throws IOException {
        var reader=new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()));
        var inputs=new ArrayList<byte[]>();
        for (String file : args) inputs.add(Files.readAllBytes(Path.of(file)));
        if (inputs.size()!=2) throw new IllegalArgumentException("Expected two GOCA examples");
        long[] times=new long[9];
        long chars=0;
        for (int batch=-5;batch<times.length;batch++) {
            long start=System.nanoTime();
            for (int i=0;i<100;i++) for (var bytes : inputs) {
                var out=new StringWriter();
                reader.read(new ByteArrayInputStream(bytes),new SvgRenderer(out));
                chars+=out.toString().length();
            }
            if (batch>=0) times[batch]=System.nanoTime()-start;
        }
        Arrays.sort(times);
        System.out.println("Java median us/page "+times[4]/200000.0+" total chars "+chars);
    }
}
