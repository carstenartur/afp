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
                    var r = new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()));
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
                try {AfpResourceLibrary.read(new ByteArrayInputStream(b));System.out.print(" lib=OK");}
                catch(Exception e) { System.out.print(" lib="+error(e)); }
            }
            if (!fields.isEmpty() && fields.getFirst().identifier()==0xd3a8fb) {
                try {
                    var image=new ImageObjectReader(new DocumentBudget(16_000_000,32_000_000),new IocaImageReader(16_000_000,true));
                    for (var f:fields) if (f.identifier()!=0xd3a8fb && f.identifier()!=0xd3a9fb) image.field(f);
                    var img=image.finish();
                    System.out.print(" image="+img.pixelWidth()+"x"+img.pixelHeight());
                } catch(Exception e) { System.out.print(" image="+error(e)); }
            }
            System.out.println();
        }
    }
}
