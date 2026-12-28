package io.github.carstenartur.afp;
import java.io.*;
import java.util.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import io.github.carstenartur.afp.render.*;
import io.github.carstenartur.afp.model.*;

public class CorpusProbe {
    static String error(Exception e) {
        StackTraceElement s=e.getStackTrace()[0];
        return e.getClass().getSimpleName()+"@"+s.getFileName()+"#"+s.getLineNumber();
    }
    public static void main(String[] args) throws Exception {
        for (String arg : args) {
            var path=Path.of(arg);
            byte[] b=Files.readAllBytes(path);
            var fields = new ArrayList<StructuredField>();
            var copy = new ByteArrayOutputStream();
            System.out.print("OBS "+path.getFileName());
            try {
                var in=new ByteArrayInputStream(b);
                for (StructuredField f; (f=StructuredField.read(in))!=null;) {
                    fields.add(f);
                    f.write(copy);
                }
                System.out.print(" exact="+Arrays.equals(b,copy.toByteArray()));
            } catch (Exception e) {System.out.print(" raw="+error(e));}
            System.out.print(" n="+fields.size()+" ids="+fields.stream().map(f->Integer.toHexString(f.identifier())).distinct().limit(22).toList());
            if (fields.stream().anyMatch(f->f.identifier()==0xd3a8af || f.identifier()==0xd3a8a8)) {
                int[] counts = new int[4];
                try {
                    var mapped=new FontResource("Monospaced",Charset.forName("Big5"),10,Map.of());
                    var r = new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()),Map.of(),Map.of("X1GT12",mapped,"X1M40T",mapped));
                    r.read(new ByteArrayInputStream(b),p->{
                        new SvgRenderer(Writer.nullWriter()).render(p);
                        counts[0]++;
                        for (var m : p.marks()) {
                            while(m instanceof PageModel.Positioned pos) m=pos.mark();
                            if (m instanceof PageModel.Text t) counts[1]+=t.value().codePointCount(0,t.value().length());
                            else if (m instanceof PageModel.Image || m instanceof PageModel.Jpeg) counts[2]++;
                            else counts[3]++;
                        }
                    },AfpResourceLibrary.EMPTY,0.4);
                    System.out.print(" doc=OK");
                } catch (Exception e) { System.out.print(" doc="+error(e)); }
                System.out.print(" counts="+Arrays.toString(counts));
            } else {
                try {
                    var lib=AfpResourceLibrary.read(new ByteArrayInputStream(b));
                    System.out.print(" lib=OK");
                    new AfpPageReader().read(InputStream.nullInputStream(),p->{},lib);
                    System.out.print(" applied=OK");
                }
                catch(Exception e) { System.out.print(" lib="+error(e)); }
            }
            if (!fields.isEmpty() && fields.getFirst().identifier()==0xd3a8fb) {
                try {
                    var reader = new AfpPageReader();
                    var img = arg.contains("IPDSpan") ? reader.recoverBilevelImage(new ByteArrayInputStream(b)) : reader.readImage(new ByteArrayInputStream(b));
                    System.out.print(" image="+img.pixelWidth()+"x"+img.pixelHeight());
                } catch(Exception e) { System.out.print(" image="+error(e)); }
            }
            System.out.println();
        }
    }
}
