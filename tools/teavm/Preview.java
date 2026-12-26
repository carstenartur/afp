import io.github.carstenartur.afp.PreviewReader;
import io.github.carstenartur.afp.PreviewIndex;
import io.github.carstenartur.afp.render.SvgWriter;
import java.io.*;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Uint8Array;

/** One indexed file per dedicated worker. */
public class Preview {
    @JSFunctor public interface Slice extends JSObject { Uint8Array read(int start,int length); }
    @JSFunctor public interface Register extends JSObject { void add(String alias,Uint8Array data); }
    @JSFunctor public interface Measure extends JSObject { double width(String alias,double size,String text); }

    private static PreviewIndex index;
    private static Slice file;

    private static final class Window extends InputStream {
        private final Slice source;
        private Uint8Array buffer;
        private int offset,position;
        Window(Slice source) { this.source=source; }
        @Override public int read() {
            if (buffer==null || position==buffer.getLength()) {
                buffer=source.read(offset,262144);
                offset+=buffer.getLength();
                position=0;
                if (buffer.getLength()==0) return -1;
            }
            return buffer.get(position++)&255;
        }
        @Override public byte[] readNBytes(int n) {
            var result=new byte[n];
            for (int i=0;i<n;i++) {
                int value=read();
                if (value<0) return java.util.Arrays.copyOf(result,i);
                result[i]=(byte)value;
            }
            return result;
        }
    }

    @JSExport public static int openDocument(Slice source,Register register,Measure measure) throws IOException {
        index=null;
        file=source;
        index=PreviewIndex.read(new Window(source),new PreviewIndex.Fonts() {
            @Override public void register(String alias,byte[] bytes) {
                var data=new Uint8Array(bytes.length);
                for (int i=0;i<bytes.length;i++) data.set(i,(short)(bytes[i]&255));
                register.add(alias,data);
            }
            @Override public double measure(String alias,double size,String run) {
                return measure.width(alias,size,run);
            }
        });
        return index.count();
    }

    @JSExport public static String renderPage(int number,String codePage) throws IOException {
        if (index==null || number<1 || number>index.count()) throw new IOException("Unknown page");
        var range=index.page(number-1);
        var input=new Window((start,length)->file.read(range.start()+start,Math.min(length,range.length()-start)));
        var writer=new StringWriter();
        new PreviewReader(codePage,10,6).read(input,page->new SvgWriter(writer,Png::encode).render(page),index);
        return writer.toString();
    }
}
