import io.github.carstenartur.afp.StructuredField;
import java.io.IOException;
import java.io.InputStream;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Uint8Array;

/** Framing experiment only. Does not check legal field order or interpret named resources. */
public class Probe {
    @JSExport
    public static int pages(Uint8Array bytes) throws IOException {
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
        int count=0;
        for (StructuredField field;(field=StructuredField.read(input))!=null;)
            if (field.identifier()==0xd3a8af) count++;
        return count;
    }
}
