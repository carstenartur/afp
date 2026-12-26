import io.github.carstenartur.afp.PreviewReader;
import io.github.carstenartur.afp.render.SvgWriter;
import java.io.StringWriter;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import java.io.IOException;
import java.io.InputStream;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Uint8Array;

/** Synchronous worker entry point. Returns only after the full grammar has accepted the stream. */
public class Preview {
    @JSFunctor
    public interface Sink extends JSObject { void page(String svg); }

    @JSExport
    public static int render(Uint8Array bytes, String codePage, double size, double advance, Sink sink)
            throws IOException {
        if (bytes.getLength()>16777216) throw new IOException("Preview input exceeds 16 MiB");
        var input=new InputStream() {
            int position;
            @Override public int read() {
                return position==bytes.getLength()?-1:bytes.get(position++)&255;
            }
            @Override public byte[] readNBytes(int n) {
                byte[] result=new byte[Math.min(n,bytes.getLength()-position)];
                for (int i=0;i<result.length;i++) result[i]=(byte)bytes.get(position++);
                return result;
            }
        };
        int[] count={0};
        new PreviewReader(codePage,size,advance).read(input,page->{
            if (++count[0]>512) throw new IOException("Preview page limit");
            var writer=new StringWriter();
            new SvgWriter(writer,image->{ throw new IOException("No preview PNG encoder"); }).render(page);
            sink.page(writer.toString());
        });
        if (count[0]==0) throw new IOException("No pages in input");
        return count[0];
    }
}
