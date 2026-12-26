import io.github.carstenartur.afp.PreviewReader;
import io.github.carstenartur.afp.render.SvgWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/** Render the browser fixture on a JVM without java.desktop. */
public class Reference {
    public static void main(String[] args) throws IOException {
        var bytes=new byte[256];
        for (int i=0;i<256;i++) bytes[i]=(byte)i;
        var reader=new PreviewReader(new String(bytes,Charset.forName("IBM500")),10,6);
        try (var input=Files.newInputStream(Path.of(args[0]))) {
            reader.read(input,page->{
                var writer=new StringWriter();
                new SvgWriter(writer,image->{ throw new IOException("Unexpected image"); }).render(page);
                System.out.print(writer);
            });
        }
    }
}
