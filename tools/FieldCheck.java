import io.github.carstenartur.afp.StructuredField;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

/** Raw structured-field round trip only. Does not interpret resources or presentation data. */
public class FieldCheck {
    public static void main(String[] args) throws Exception {
        for (String file : args) {
            var hash=MessageDigest.getInstance("SHA-256");
            int pages=0,fields=0,objects=0;
            try (var in=new BufferedInputStream(Files.newInputStream(Path.of(file)));
                 var out=new DigestOutputStream(OutputStream.nullOutputStream(),hash)) {
                for (StructuredField field;(field=StructuredField.read(in))!=null;) {
                    fields++;
                    if (field.identifier()==0xd3a8af) pages++;
                    if (field.identifier()==0xd3a8bb) objects++;
                    field.write(out);
                }
            }
            System.out.println(HexFormat.of().formatHex(hash.digest())+" "+pages+" "+fields+" "+objects);
        }
    }
}
