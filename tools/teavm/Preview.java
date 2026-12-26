import io.github.carstenartur.afp.PreviewReader;
import io.github.carstenartur.afp.PreviewIndex;
import io.github.carstenartur.afp.render.SvgWriter;
import io.github.carstenartur.afp.model.RasterPixels;
import java.io.*;
import org.teavm.interop.Async;
import org.teavm.interop.AsyncCallback;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Uint8Array;

/** One indexed file per dedicated worker. */
public class Preview {
    @JSFunctor public interface Slice extends JSObject { Uint8Array read(int start,int length); }
    @JSFunctor public interface Register extends JSObject { void add(String alias,Uint8Array data); }
    @JSFunctor public interface Measure extends JSObject { double width(String alias,double size,String text); }

    @JSFunctor public interface Direction extends JSObject { boolean rtl(String text); }
    @org.teavm.jso.JSBody(params="text",script="return text.normalize('NFC');")
    private static native String nfc(String text);

    @JSFunctor public interface Pixels extends JSObject { void done(Uint8Array bytes); }
    @JSFunctor public interface Jpeg extends JSObject { void decode(Uint8Array data,int width,int height,Pixels result); }
    @JSFunctor public interface Reply extends JSObject { void done(String error,String value); }

    private static Jpeg decoder;
    @Async private static native Uint8Array decode(Uint8Array data,int width,int height);
    private static void decode(Uint8Array data,int width,int height,AsyncCallback<Uint8Array> result) {
        decoder.decode(data,width,height,result::complete);
    }

    private static RasterPixels jpeg(byte[] bytes,int width,int height,int max) throws IOException {
        if (bytes.length<4 || (bytes[0]&255)!=255 || (bytes[1]&255)!=216 || (long)width*height>max)
            throw new IOException("Invalid JPEG input");
        var input=new Uint8Array(bytes.length);
        for (int i=0;i<bytes.length;i++) input.set(i,(short)(bytes[i]&255));
        var pixels=decode(input,width,height);
        if (pixels==null || pixels.getLength()!=4*width*height) throw new IOException("Invalid JPEG data or dimensions");
        var rgb=new int[width*height];
        for (int i=0;i<rgb.length;i++) rgb[i]=0xff000000|(pixels.get(4*i)<<16)|(pixels.get(4*i+1)<<8)|pixels.get(4*i+2);
        return new RasterPixels(width,height,rgb);
    }

    @JSExport public static void openDocument(Slice source,Register register,Measure measure,Jpeg jpeg,Direction direction,Reply callback) {
        decoder=jpeg;
        new Thread(()->{
            try { callback.done(null,Integer.toString(open(source,register,measure,direction))); }
            catch (Exception e) { callback.done(message(e),null); }
        }).start();
    }
    @JSExport public static void renderPage(int number,String codePage,Reply callback) {
        new Thread(()->{
            try { callback.done(null,render(number,codePage)); }
            catch (Exception e) { callback.done(message(e),null); }
        }).start();
    }
    private static String message(Exception e) { return e.getMessage()==null?"Invalid AFP document":e.getMessage(); }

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

    private static int open(Slice source,Register register,Measure measure,Direction direction) throws IOException {
        index=null;
        file=source;
        index=PreviewIndex.read(new Window(source),new PreviewIndex.Fonts() {
            @Override public String normalize(String text) { return nfc(text); }
            @Override public boolean rtl(String text) { return direction.rtl(text); }
            @Override public void register(String alias,byte[] bytes) {
                var data=new Uint8Array(bytes.length);
                for (int i=0;i<bytes.length;i++) data.set(i,(short)(bytes[i]&255));
                register.add(alias,data);
            }
            @Override public double measure(String alias,double size,String run) {
                return measure.width(alias,size,run);
            }
        },Preview::jpeg);
        return index.count();
    }

    private static String render(int number,String codePage) throws IOException {
        if (index==null || number<1 || number>index.count()) throw new IOException("Unknown page");
        var range=index.page(number-1);
        var input=new Window((start,length)->file.read(range.start()+start,Math.min(length,range.length()-start)));
        var writer=new StringWriter();
        new PreviewReader(codePage,10,6).read(input,page->new SvgWriter(writer,Png::encode).render(page),index);
        return writer.toString();
    }
}
