import java.io.*;
import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.render.*;
import org.teavm.jso.JSExport;
public class Render {
  @JSExport public static String svg(byte[] data) throws IOException {
    var writer=new StringWriter();
    new AfpPageReader().read(new ByteArrayInputStream(data),new SvgRenderer(writer));
    return writer.toString();
  }
}
